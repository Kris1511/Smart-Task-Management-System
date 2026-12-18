package com.taskflow.common.security;

import java.util.Base64;
import java.util.List;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import com.nimbusds.jose.jwk.source.ImmutableSecret;

/** HS256 signing key, encoder and a decoder that checks signature, expiry, issuer and audience. */
@Configuration(proxyBeanMethods = false)
public class JwtConfig {

	static final int MIN_KEY_BYTES = 32;

	@Bean
	SecretKey jwtSigningKey(SecurityProperties properties) {
		return signingKey(properties.jwt().secret());
	}

	@Bean
	JwtEncoder jwtEncoder(SecretKey jwtSigningKey) {
		return new NimbusJwtEncoder(new ImmutableSecret<>(jwtSigningKey));
	}

	@Bean
	JwtDecoder jwtDecoder(SecretKey jwtSigningKey, SecurityProperties properties) {
		return decoder(jwtSigningKey, properties.jwt());
	}

	/** Fails fast at startup when the secret is missing or too weak. */
	static SecretKey signingKey(String base64Secret) {
		if (base64Secret == null || base64Secret.isBlank()) {
			throw new IllegalStateException("taskflow.security.jwt.secret (JWT_SECRET) must be set");
		}
		byte[] bytes;
		try {
			bytes = Base64.getDecoder().decode(base64Secret.trim());
		}
		catch (IllegalArgumentException ex) {
			throw new IllegalStateException("JWT_SECRET must be base64-encoded", ex);
		}
		if (bytes.length < MIN_KEY_BYTES) {
			throw new IllegalStateException("JWT_SECRET must decode to at least " + MIN_KEY_BYTES + " bytes");
		}
		return new SecretKeySpec(bytes, "HmacSHA256");
	}

	static JwtDecoder decoder(SecretKey key, SecurityProperties.Jwt settings) {
		NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
		OAuth2TokenValidator<Jwt> audience = new JwtClaimValidator<List<String>>(JwtClaimNames.AUD,
				aud -> aud != null && aud.contains(settings.audience()));
		OAuth2TokenValidator<Jwt> role = new JwtClaimValidator<String>(JwtTokenService.ROLE_CLAIM,
				value -> value != null && isKnownRole(value));
		decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
				JwtValidators.createDefaultWithIssuer(settings.issuer()), audience, role));
		return decoder;
	}

	private static boolean isKnownRole(String value) {
		for (Role r : Role.values()) {
			if (r.name().equals(value)) {
				return true;
			}
		}
		return false;
	}
}
