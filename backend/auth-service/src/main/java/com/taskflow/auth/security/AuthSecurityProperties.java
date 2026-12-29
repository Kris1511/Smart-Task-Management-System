package com.taskflow.auth.security;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings only the auth module uses. Bound from the same {@code taskflow.security.*} keys as the shared
 * {@link com.taskflow.common.security.SecurityProperties}, so existing configuration keeps working.
 */
@ConfigurationProperties("taskflow.security")
public record AuthSecurityProperties(
		@DefaultValue AccessToken jwt,
		@DefaultValue Refresh refresh,
		@DefaultValue LoginRateLimit loginRateLimit) {

	/** Lifetime of the access tokens this module issues ({@code taskflow.security.jwt.access-token-ttl}). */
	public record AccessToken(@DefaultValue("15m") Duration accessTokenTtl) {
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
