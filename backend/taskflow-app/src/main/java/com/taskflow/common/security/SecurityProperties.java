package com.taskflow.common.security;

import java.time.Duration;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Security settings ({@code taskflow.security.*}). Secrets come from the environment only.
 *
 * @param corsAllowedOrigins exact origins allowed to call the API cross-origin; empty = same-origin only
 */
@ConfigurationProperties("taskflow.security")
public record SecurityProperties(
		Jwt jwt,
		@DefaultValue Refresh refresh,
		@DefaultValue LoginRateLimit loginRateLimit,
		@DefaultValue List<String> corsAllowedOrigins) {

	/**
	 * @param secret base64-encoded HMAC key, at least 32 bytes after decoding
	 */
	public record Jwt(
			String secret,
			@DefaultValue("taskflow") String issuer,
			@DefaultValue("taskflow-api") String audience,
			@DefaultValue("15m") Duration accessTokenTtl) {
	}

	/**
	 * Refresh token, sent only as an HttpOnly cookie scoped to {@code /api/auth}.
	 *
	 * @param rotationGrace how long a just-rotated token is still accepted (parallel tabs refreshing at once)
	 */
	public record Refresh(
			@DefaultValue("7d") Duration ttl,
			@DefaultValue("taskflow_refresh") String cookieName,
			@DefaultValue("/api/auth") String cookiePath,
			@DefaultValue("true") boolean cookieSecure,
			@DefaultValue("30s") Duration rotationGrace) {
	}

	public record LoginRateLimit(
			@DefaultValue("5") int maxFailuresPerEmail,
			@DefaultValue("20") int maxFailuresPerIp,
			@DefaultValue("15m") Duration window) {
	}
}
