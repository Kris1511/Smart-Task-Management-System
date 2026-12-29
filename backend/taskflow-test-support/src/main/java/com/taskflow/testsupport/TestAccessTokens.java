package com.taskflow.testsupport;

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
		SecurityProperties.Jwt settings = security.jwt();
		Instant now = Instant.now();
		JwtClaimsSet claims = JwtClaimsSet.builder()
				.issuer(settings.issuer())
				.audience(List.of(settings.audience()))
				.subject(Long.toString(userId))
				.claim(JwtClaims.ROLE, role.name())
				.issuedAt(now)
				.expiresAt(now.plusSeconds(900))
				.id(UUID.randomUUID().toString())
				.build();
		JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).type("JWT").build();
		return "Bearer " + new NimbusJwtEncoder(new ImmutableSecret<>(JwtConfig.signingKey(settings.secret())))
				.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
	}
}
