package com.taskflow.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.function.Consumer;

import javax.crypto.SecretKey;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import com.nimbusds.jose.jwk.source.ImmutableSecret;

/** The decoder must reject every token that was not issued by us for this API and is not current. */
class JwtConfigTest {

	private static final SecurityProperties.Jwt SETTINGS =
			new SecurityProperties.Jwt(randomSecret(), "taskflow", "taskflow-api", Duration.ofMinutes(15));

	private final SecretKey key = JwtConfig.signingKey(SETTINGS.secret());
	private final JwtDecoder decoder = JwtConfig.decoder(key, SETTINGS);

	@Test
	void tokenIssuedByServiceIsAccepted() {
		JwtTokenService service = service(Clock.systemUTC());

		JwtTokenService.IssuedToken issued = service.issue(42L, Role.PROJECT_MANAGER);
		Jwt jwt = decoder.decode(issued.value());

		assertThat(issued.expiresInSeconds()).isEqualTo(900);
		assertThat(jwt.getSubject()).isEqualTo("42");
		assertThat(jwt.getClaimAsString(JwtTokenService.ROLE_CLAIM)).isEqualTo("PROJECT_MANAGER");
		assertThat(jwt.getAudience()).containsExactly("taskflow-api");
		assertThat(jwt.getId()).isNotBlank();
		assertThat(jwt.getHeaders()).containsEntry("alg", "HS256");
	}

	@Test
	void expiredTokenIsRejected() {
		// Issued 20 minutes ago with a 15 minute lifetime: past the decoder's 60 s clock-skew allowance.
		Clock past = Clock.fixed(Instant.now().minus(Duration.ofMinutes(20)), ZoneOffset.UTC);
		String token = service(past).issue(1L, Role.EMPLOYEE).value();

		assertThatThrownBy(() -> decoder.decode(token)).isInstanceOf(JwtException.class);
	}

	@Test
	void wrongIssuerIsRejected() {
		assertRejected(claims -> claims.issuer("someone-else"));
	}

	@Test
	void wrongAudienceIsRejected() {
		assertRejected(claims -> claims.audience(List.of("another-api")));
	}

	@Test
	void missingOrUnknownRoleIsRejected() {
		assertRejected(claims -> claims.claim(JwtTokenService.ROLE_CLAIM, "SUPERUSER"));
		assertRejected(claims -> claims.claims(map -> map.remove(JwtTokenService.ROLE_CLAIM)));
	}

	@Test
	void tokenSignedWithAnotherKeyIsRejected() {
		SecretKey otherKey = JwtConfig.signingKey(randomSecret());
		String forged = encode(otherKey, validClaims().build());

		assertThatThrownBy(() -> decoder.decode(forged)).isInstanceOf(JwtException.class);
	}

	@Test
	void tamperedPayloadIsRejected() {
		String token = encode(key, validClaims().build());
		String[] parts = token.split("\\.");
		String elevated = new String(Base64.getUrlDecoder().decode(parts[1])).replace("EMPLOYEE", "ADMIN");
		String tampered = parts[0] + "." + Base64.getUrlEncoder().withoutPadding().encodeToString(elevated.getBytes())
				+ "." + parts[2];

		assertThatThrownBy(() -> decoder.decode(tampered)).isInstanceOf(JwtException.class);
	}

	@Test
	void unsignedTokenIsRejected() {
		String header = Base64.getUrlEncoder().withoutPadding().encodeToString("{\"alg\":\"none\"}".getBytes());
		String payload = encode(key, validClaims().build()).split("\\.")[1];

		assertThatThrownBy(() -> decoder.decode(header + "." + payload + ".")).isInstanceOf(JwtException.class);
	}

	@Test
	void missingWeakOrMalformedSecretFailsFast() {
		assertThatThrownBy(() -> JwtConfig.signingKey(null)).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> JwtConfig.signingKey("  ")).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> JwtConfig.signingKey("not base64 !!")).isInstanceOf(IllegalStateException.class);
		String shortKey = Base64.getEncoder().encodeToString(new byte[JwtConfig.MIN_KEY_BYTES - 1]);
		assertThatThrownBy(() -> JwtConfig.signingKey(shortKey))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("at least 32 bytes");
	}

	private void assertRejected(Consumer<JwtClaimsSet.Builder> change) {
		JwtClaimsSet.Builder claims = validClaims();
		change.accept(claims);
		String token = encode(key, claims.build());
		assertThatThrownBy(() -> decoder.decode(token)).isInstanceOf(JwtException.class);
	}

	private static JwtClaimsSet.Builder validClaims() {
		Instant now = Instant.now();
		return JwtClaimsSet.builder()
				.issuer("taskflow")
				.audience(List.of("taskflow-api"))
				.subject("7")
				.claim(JwtTokenService.ROLE_CLAIM, "EMPLOYEE")
				.issuedAt(now)
				.expiresAt(now.plus(Duration.ofMinutes(5)));
	}

	private static String encode(SecretKey signingKey, JwtClaimsSet claims) {
		NimbusJwtEncoder encoder = new NimbusJwtEncoder(new ImmutableSecret<>(signingKey));
		JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
		return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
	}

	private JwtTokenService service(Clock clock) {
		SecurityProperties properties = new SecurityProperties(SETTINGS,
				new SecurityProperties.Refresh(Duration.ofDays(7), "c", "/api/auth", true, Duration.ofSeconds(30)),
				new SecurityProperties.LoginRateLimit(5, 20, Duration.ofMinutes(15)), List.of());
		return new JwtTokenService(new NimbusJwtEncoder(new ImmutableSecret<>(key)), properties, clock);
	}

	private static String randomSecret() {
		byte[] bytes = new byte[32];
		new SecureRandom().nextBytes(bytes);
		return Base64.getEncoder().encodeToString(bytes);
	}
}
