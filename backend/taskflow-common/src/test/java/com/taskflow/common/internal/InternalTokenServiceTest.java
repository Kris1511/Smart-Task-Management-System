package com.taskflow.common.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import javax.crypto.SecretKey;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.taskflow.common.redis.RedisAccess;
import com.taskflow.common.security.JwtClaims;
import com.taskflow.common.security.JwtConfig;
import com.taskflow.common.security.RevokedSessions;
import com.taskflow.common.security.SecurityProperties;

/** Service tokens are accepted only on /internal/**, and user tokens never are. */
class InternalTokenServiceTest {

	private final String internalSecret = randomSecret();
	private final SecretKey internalKey = JwtConfig.hmacKey(internalSecret, "p", "INTERNAL_TOKEN_SECRET");
	private final JwtDecoder decoder = InternalTokenService.decoder(internalKey);

	@Test
	void issuedTokenNamesTheCallingServiceAndIsAccepted() {
		InternalTokenService tokens = new InternalTokenService(internalKey, "task-service", Duration.ofSeconds(60),
				Clock.systemUTC());

		Jwt jwt = decoder.decode(tokens.token());

		assertThat(jwt.getSubject()).isEqualTo("task-service");
		assertThat(jwt.getClaimAsString("iss")).isEqualTo("task-service");
		assertThat(jwt.getAudience()).containsExactly(InternalTokenService.AUDIENCE);
		assertThat(jwt.getClaimAsString(JwtClaims.ROLE)).isNull();
		assertThat(jwt.getExpiresAt()).isBefore(Instant.now().plusSeconds(61));
	}

	@Test
	void tokenIsReusedUntilThreeQuartersOfItsLifetime() {
		MutableClock clock = new MutableClock(Instant.parse("2026-12-21T10:00:00Z"));
		InternalTokenService tokens = new InternalTokenService(internalKey, "task-service", Duration.ofSeconds(60), clock);

		String first = tokens.token();
		clock.advance(Duration.ofSeconds(44));
		assertThat(tokens.token()).isSameAs(first);
		clock.advance(Duration.ofSeconds(1));
		assertThat(tokens.token()).isNotEqualTo(first);
	}

	@Test
	void expiredServiceTokenIsRejected() {
		Clock past = Clock.fixed(Instant.now().minus(Duration.ofMinutes(5)), ZoneOffset.UTC);
		String token = new InternalTokenService(internalKey, "task-service", Duration.ofSeconds(60), past).token();

		assertThatThrownBy(() -> decoder.decode(token)).isInstanceOf(JwtException.class);
	}

	@Test
	void userAccessTokenIsRejectedEvenWhenSignedWithTheInternalKey() {
		Instant now = Instant.now();
		JwtClaimsSet userClaims = JwtClaimsSet.builder()
				.issuer("taskflow").audience(List.of("taskflow-api")).subject("7").claim(JwtClaims.ROLE, "ADMIN")
				.issuedAt(now).expiresAt(now.plusSeconds(300)).build();

		assertThatThrownBy(() -> decoder.decode(encode(internalKey, userClaims))).isInstanceOf(JwtException.class);
	}

	@Test
	void tokenSignedWithAnotherKeyIsRejected() {
		SecretKey userKey = JwtConfig.signingKey(randomSecret());
		Instant now = Instant.now();
		JwtClaimsSet claims = JwtClaimsSet.builder()
				.issuer("task-service").subject("task-service").audience(List.of(InternalTokenService.AUDIENCE))
				.issuedAt(now).expiresAt(now.plusSeconds(60)).build();

		assertThatThrownBy(() -> decoder.decode(encode(userKey, claims))).isInstanceOf(JwtException.class);
	}

	@Test
	void serviceTokenIsRejectedByTheUserTokenDecoder() {
		String userSecret = randomSecret();
		JwtDecoder userDecoder = JwtConfig.decoder(JwtConfig.signingKey(userSecret),
				new SecurityProperties.Jwt(userSecret, "taskflow", "taskflow-api"), new RevokedSessions(new RedisAccess(null)));
		// Even if someone configured both secrets the same, audience and role checks still reject it.
		String token = new InternalTokenService(JwtConfig.signingKey(userSecret), "task-service", Duration.ofSeconds(60),
				Clock.systemUTC()).token();

		assertThatThrownBy(() -> userDecoder.decode(token)).isInstanceOf(JwtException.class);
	}

	@Test
	void withoutSecretNothingCanBeIssuedOrValidated() {
		InternalTokenService disabled = InternalTokenService.disabled("task-service");

		assertThat(disabled.enabled()).isFalse();
		assertThatThrownBy(disabled::token).isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("INTERNAL_TOKEN_SECRET");
		assertThatThrownBy(disabled::decoder).isInstanceOf(IllegalStateException.class);
	}

	@Test
	void startupFailsWhenInternalSecretEqualsTheUserTokenSecretOrIsWeak() {
		InternalSecurityConfig config = new InternalSecurityConfig();
		SecurityProperties security = new SecurityProperties(
				new SecurityProperties.Jwt(internalSecret, "taskflow", "taskflow-api"));
		MockEnvironment environment = new MockEnvironment().withProperty("spring.application.name", "task-service");

		assertThatThrownBy(() -> config.internalTokenService(properties(internalSecret), security, environment,
				Clock.systemUTC()))
				.isInstanceOf(IllegalStateException.class)
				.hasMessage("INTERNAL_TOKEN_SECRET must be different from JWT_SECRET");
		String shortSecret = Base64.getEncoder().encodeToString(new byte[16]);
		assertThatThrownBy(() -> config.internalTokenService(properties(shortSecret), security, environment,
				Clock.systemUTC()))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("INTERNAL_TOKEN_SECRET must decode to at least 32 bytes");

		InternalTokenService ok = config.internalTokenService(properties(randomSecret()), security, environment,
				Clock.systemUTC());
		assertThat(ok.enabled()).isTrue();
		assertThat(ok.serviceName()).isEqualTo("task-service");
	}

	@Test
	void retriesAndTimeoutsAreBounded() {
		assertThatThrownBy(() -> new InternalCallProperties(null, Duration.ofSeconds(60), Duration.ofSeconds(2),
				Duration.ofSeconds(5), InternalCallProperties.MAX_RETRIES_LIMIT + 1, Duration.ZERO, Map.of()))
				.isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> new InternalCallProperties(null, Duration.ofSeconds(60), Duration.ZERO,
				Duration.ofSeconds(5), 2, Duration.ZERO, Map.of()))
				.isInstanceOf(IllegalStateException.class);
		assertThat(properties(null).enabled()).isFalse();
		assertThat(properties("  ").enabled()).isFalse();
	}

	private static InternalCallProperties properties(String secret) {
		return new InternalCallProperties(secret, Duration.ofSeconds(60), Duration.ofSeconds(2), Duration.ofSeconds(5), 2,
				Duration.ofMillis(200), Map.of("project", URI.create("http://localhost:8082")));
	}

	private static String encode(SecretKey key, JwtClaimsSet claims) {
		NimbusJwtEncoder encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
		return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
	}

	static String randomSecret() {
		byte[] bytes = new byte[32];
		new SecureRandom().nextBytes(bytes);
		return Base64.getEncoder().encodeToString(bytes);
	}

	private static final class MutableClock extends Clock {

		private Instant now;

		MutableClock(Instant now) {
			this.now = now;
		}

		void advance(Duration duration) {
			now = now.plus(duration);
		}

		@Override
		public ZoneId getZone() {
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(ZoneId zone) {
			return this;
		}

		@Override
		public Instant instant() {
			return now;
		}
	}
}
