package com.taskflow.auth.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

import com.taskflow.common.security.JwtClaims;
import com.taskflow.common.security.Role;
import com.taskflow.common.security.SecurityProperties;

/**
 * Issues short-lived HS256 access tokens. Claims: {@code iss}, {@code aud}, {@code sub} (user ID),
 * {@code role}, {@code sid} (session ID), {@code iat}, {@code exp}, {@code jti}. No personal data beyond the ID and role.
 */
@Service
public class JwtTokenService {

	private final JwtEncoder encoder;
	private final SecurityProperties.Jwt settings;
	private final Duration ttl;
	private final Clock clock;

	public JwtTokenService(JwtEncoder encoder, SecurityProperties properties, AuthSecurityProperties authProperties,
			Clock clock) {
		this.encoder = encoder;
		this.settings = properties.jwt();
		this.ttl = authProperties.jwt().accessTokenTtl();
		this.clock = clock;
	}

	/** @param sessionId the session the token ends with */
	public IssuedToken issue(long userId, Role role, String sessionId) {
		Instant now = Instant.now(clock);
		Instant expiresAt = now.plus(ttl);
		JwtClaimsSet claims = JwtClaimsSet.builder()
				.issuer(settings.issuer())
				.audience(List.of(settings.audience()))
				.subject(Long.toString(userId))
				.claim(JwtClaims.ROLE, role.name())
				.claim(JwtClaims.SESSION, sessionId)
				.issuedAt(now)
				.expiresAt(expiresAt)
				.id(UUID.randomUUID().toString())
				.build();
		JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).type("JWT").build();
		String value = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
		return new IssuedToken(value, ttl.toSeconds());
	}

	public record IssuedToken(String value, long expiresInSeconds) {
	}
}
