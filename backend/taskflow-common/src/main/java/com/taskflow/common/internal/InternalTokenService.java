package com.taskflow.common.internal;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import javax.crypto.SecretKey;

import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import com.nimbusds.jose.jwk.source.ImmutableSecret;

/**
 * Short-lived tokens that prove a request on {@code /internal/**} comes from another TaskFlow service.
 * Signed with INTERNAL_TOKEN_SECRET (never the user-token key) and addressed to {@value #AUDIENCE}, so a user's
 * access token is never accepted here and a service token is never accepted on {@code /api/**}.
 * Claims: {@code iss} and {@code sub} = calling service name, {@code aud}, {@code iat}, {@code exp}, {@code jti}.
 */
public final class InternalTokenService {

	public static final String AUDIENCE = "taskflow-internal";

	private final SecretKey key;
	private final JwtEncoder encoder;
	private final String serviceName;
	private final Duration ttl;
	private final Clock clock;
	private final Object lock = new Object();
	private volatile Issued current;

	public InternalTokenService(SecretKey key, String serviceName, Duration ttl, Clock clock) {
		this.key = key;
		this.encoder = key != null ? new NimbusJwtEncoder(new ImmutableSecret<>(key)) : null;
		this.serviceName = serviceName;
		this.ttl = ttl;
		this.clock = clock;
	}

	/** For a process without INTERNAL_TOKEN_SECRET: it cannot call other services or be called by them. */
	public static InternalTokenService disabled(String serviceName) {
		return new InternalTokenService(null, serviceName, Duration.ofSeconds(1), Clock.systemUTC());
	}

	public boolean enabled() {
		return key != null;
	}

	public String serviceName() {
		return serviceName;
	}

	/** A token for this service; reused until three quarters of its lifetime have passed. */
	public String token() {
		requireEnabled();
		Instant now = Instant.now(clock);
		Issued issued = current;
		if (issued == null || !now.isBefore(issued.renewAt())) {
			synchronized (lock) {
				issued = current;
				if (issued == null || !now.isBefore(issued.renewAt())) {
					issued = issue(now);
					current = issued;
				}
			}
		}
		return issued.value();
	}

	/** Accepts only unexpired HS256 tokens signed with the internal key, addressed to {@value #AUDIENCE}. */
	public JwtDecoder decoder() {
		requireEnabled();
		return decoder(key);
	}

	static JwtDecoder decoder(SecretKey key) {
		NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
		OAuth2TokenValidator<Jwt> audience = new JwtClaimValidator<List<String>>(JwtClaimNames.AUD,
				aud -> aud != null && aud.contains(AUDIENCE));
		OAuth2TokenValidator<Jwt> caller = new JwtClaimValidator<String>(JwtClaimNames.SUB,
				sub -> sub != null && !sub.isBlank());
		decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(JwtValidators.createDefault(), audience, caller));
		return decoder;
	}

	private Issued issue(Instant now) {
		Instant expiresAt = now.plus(ttl);
		JwtClaimsSet claims = JwtClaimsSet.builder()
				.issuer(serviceName)
				.subject(serviceName)
				.audience(List.of(AUDIENCE))
				.issuedAt(now)
				.expiresAt(expiresAt)
				.id(UUID.randomUUID().toString())
				.build();
		JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).type("JWT").build();
		String value = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
		return new Issued(value, now.plus(ttl.multipliedBy(3).dividedBy(4)));
	}

	private void requireEnabled() {
		if (key == null) {
			throw new IllegalStateException(
					"taskflow.internal.token-secret (INTERNAL_TOKEN_SECRET) must be set for service-to-service calls");
		}
	}

	private record Issued(String value, Instant renewAt) {
	}
}
