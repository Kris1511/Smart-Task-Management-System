package com.taskflow.auth.web;

import java.time.Duration;

import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import com.taskflow.auth.security.AuthSecurityProperties;

/**
 * Builds the refresh-token cookie: HttpOnly (no JavaScript access), SameSite=Strict (not sent on
 * cross-site requests, which is the CSRF protection), Secure outside local dev, and scoped to
 * /api/auth so it is never sent with ordinary API calls.
 */
@Component
public class RefreshCookies {

	private final AuthSecurityProperties.Refresh settings;

	public RefreshCookies(AuthSecurityProperties properties) {
		this.settings = properties.refresh();
	}

	public String name() {
		return settings.cookieName();
	}

	public ResponseCookie issue(String value, Duration maxAge) {
		return base(value).maxAge(maxAge).build();
	}

	public ResponseCookie clear() {
		return base("").maxAge(Duration.ZERO).build();
	}

	private ResponseCookie.ResponseCookieBuilder base(String value) {
		return ResponseCookie.from(settings.cookieName(), value)
				.httpOnly(true)
				.secure(settings.cookieSecure())
				.sameSite("Strict")
				.path(settings.cookiePath());
	}
}
