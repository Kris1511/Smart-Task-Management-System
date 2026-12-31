package com.taskflow.testsupport;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.taskflow.common.security.JwtClaims;
import com.taskflow.common.security.JwtConfig;
import com.taskflow.common.security.Role;
import com.taskflow.common.security.SecurityProperties;

/**
 * Access tokens like the ones the auth service issues, signed with the test's own key, so other services can be
 * tested without it. That real tokens pass the same decoder is covered by the auth service's JwtTokenServiceTest.
 */
public final class TestAccessTokens {

	private TestAccessTokens() {
	}

	/** Authorization header value for {@code userId} with {@code role}. */
	public static String bearer(SecurityProperties security, long userId, Role role) {
		return "Bearer " + token(security, userId, role, Duration.ofMinutes(15));
	}

	/** An access token that ends after {@code lifetime}; negative = it has ended already. It belongs to no session. */
	public static String token(SecurityProperties security, long userId, Role role, Duration lifetime) {
		return token(security, userId, role, null, lifetime);
	}

	/** @param sessionId may be null, as in tokens from before sessions had an ID */
	public static String token(SecurityProperties security, long userId, Role role, String sessionId, Duration lifetime) {
		SecurityProperties.Jwt settings = security.jwt();
		Instant end = Instant.now().plus(lifetime);
		JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
				.issuer(settings.issuer())
				.audience(List.of(settings.audience()))
				.subject(Long.toString(userId))
				.claim(JwtClaims.ROLE, role.name())
				.issuedAt(end.minus(Duration.ofMinutes(15)))
				.expiresAt(end)
				.id(UUID.randomUUID().toString());
		if (sessionId != null) {
			claims.claim(JwtClaims.SESSION, sessionId);
		}
		JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).type("JWT").build();
		return new NimbusJwtEncoder(new ImmutableSecret<>(JwtConfig.signingKey(settings.secret())))
				.encode(JwtEncoderParameters.from(header, claims.build())).getTokenValue();
	}
}
