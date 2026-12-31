package com.taskflow.auth.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;

import javax.crypto.SecretKey;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.taskflow.common.redis.RedisAccess;
import com.taskflow.common.security.JwtClaims;
import com.taskflow.common.security.JwtConfig;
import com.taskflow.common.security.RevokedSessions;
import com.taskflow.common.security.Role;
import com.taskflow.common.security.SecurityProperties;

/** Tokens the auth module issues must pass the shared decoder every service uses, and only while current. */
class JwtTokenServiceTest {

	private static final SecurityProperties.Jwt SETTINGS =
			new SecurityProperties.Jwt(randomSecret(), "taskflow", "taskflow-api");

	private final SecretKey key = JwtConfig.signingKey(SETTINGS.secret());
	private final JwtDecoder decoder = JwtConfig.decoder(key, SETTINGS, new RevokedSessions(new RedisAccess(null)));

	@Test
	void tokenIssuedByServiceIsAccepted() {
		JwtTokenService service = service(Clock.systemUTC());

		JwtTokenService.IssuedToken issued = service.issue(42L, Role.PROJECT_MANAGER, "session-1");
		Jwt jwt = decoder.decode(issued.value());

		assertThat(issued.expiresInSeconds()).isEqualTo(900);
		assertThat(jwt.getSubject()).isEqualTo("42");
		assertThat(jwt.getClaimAsString(JwtClaims.ROLE)).isEqualTo("PROJECT_MANAGER");
		assertThat(jwt.getAudience()).containsExactly("taskflow-api");
		assertThat(jwt.getClaimAsString(JwtClaims.SESSION)).isEqualTo("session-1");
		assertThat(jwt.getId()).isNotBlank();
		assertThat(jwt.getHeaders()).containsEntry("alg", "HS256");
	}

	@Test
	void expiredTokenIsRejected() {
		// Issued 20 minutes ago with a 15 minute lifetime: past the decoder's 60 s clock-skew allowance.
		Clock past = Clock.fixed(Instant.now().minus(Duration.ofMinutes(20)), ZoneOffset.UTC);
		String token = service(past).issue(1L, Role.EMPLOYEE, "session-1").value();

		assertThatThrownBy(() -> decoder.decode(token)).isInstanceOf(JwtException.class);
	}

	private JwtTokenService service(Clock clock) {
		SecurityProperties properties = new SecurityProperties(SETTINGS);
		AuthSecurityProperties authProperties = new AuthSecurityProperties(
				new AuthSecurityProperties.AccessToken(Duration.ofMinutes(15)),
				new AuthSecurityProperties.Refresh(Duration.ofDays(7), "c", "/api/auth", true, Duration.ofSeconds(30)),
				new AuthSecurityProperties.LoginRateLimit(5, 20, Duration.ofMinutes(15)), null, null, null);
		return new JwtTokenService(new NimbusJwtEncoder(new ImmutableSecret<>(key)), properties, authProperties, clock);
	}

	private static String randomSecret() {
		byte[] bytes = new byte[32];
		new SecureRandom().nextBytes(bytes);
		return Base64.getEncoder().encodeToString(bytes);
	}
}
