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
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

/**
 * HS256 signing key and a decoder that checks signature, expiry, issuer, audience and role.
 * Only the auth module issues tokens; it builds its encoder from the same {@link SecretKey} bean.
 */
@Configuration(proxyBeanMethods = false)
public class JwtConfig {

	public static final int MIN_KEY_BYTES = 32;

	@Bean
	SecretKey jwtSigningKey(SecurityProperties properties) {
		return signingKey(properties.jwt().secret());
	}

	@Bean
	JwtDecoder jwtDecoder(SecretKey jwtSigningKey, SecurityProperties properties) {
		return decoder(jwtSigningKey, properties.jwt());
	}

	/** Fails fast at startup when the secret is missing or too weak. */
	public static SecretKey signingKey(String base64Secret) {
		return hmacKey(base64Secret, "taskflow.security.jwt.secret", "JWT_SECRET");
	}

	/**
	 * An HS256 key from a base64 secret; fails fast when it is missing, not base64 or shorter than 32 bytes.
	 * The messages name the setting and its environment variable, never the value.
	 */
	public static SecretKey hmacKey(String base64Secret, String property, String envVariable) {
		if (base64Secret == null || base64Secret.isBlank()) {
			throw new IllegalStateException(property + " (" + envVariable + ") must be set");
		}
		byte[] bytes;
		try {
			bytes = Base64.getDecoder().decode(base64Secret.trim());
		}
		catch (IllegalArgumentException ex) {
			throw new IllegalStateException(envVariable + " must be base64-encoded", ex);
		}
		if (bytes.length < MIN_KEY_BYTES) {
			throw new IllegalStateException(envVariable + " must decode to at least " + MIN_KEY_BYTES + " bytes");
		}
		return new SecretKeySpec(bytes, "HmacSHA256");
	}

	public static JwtDecoder decoder(SecretKey key, SecurityProperties.Jwt settings) {
		NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
		OAuth2TokenValidator<Jwt> audience = new JwtClaimValidator<List<String>>(JwtClaimNames.AUD,
				aud -> aud != null && aud.contains(settings.audience()));
		OAuth2TokenValidator<Jwt> role = new JwtClaimValidator<String>(JwtClaims.ROLE,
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
