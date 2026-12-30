package com.taskflow.common.security;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Security settings every service needs ({@code taskflow.security.*}). Secrets come from the environment only.
 * Settings only the auth module uses (token lifetime, refresh cookie, login rate limit) are bound separately
 * by that module from the same prefix.
 */
@ConfigurationProperties("taskflow.security")
public record SecurityProperties(Jwt jwt) {

	/**
	 * What an access token must carry to be accepted.
	 *
	 * @param secret base64-encoded HMAC key, at least 32 bytes after decoding
	 */
	public record Jwt(
			String secret,
			@DefaultValue("taskflow") String issuer,
			@DefaultValue("taskflow-api") String audience) {
	}
}
