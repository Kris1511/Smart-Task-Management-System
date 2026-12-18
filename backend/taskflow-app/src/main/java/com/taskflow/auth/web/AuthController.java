package com.taskflow.auth.web;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.taskflow.auth.dto.AuthDtos.AuthResponse;
import com.taskflow.auth.dto.AuthDtos.ChangePasswordRequest;
import com.taskflow.auth.dto.AuthDtos.LoginRequest;
import com.taskflow.auth.dto.AuthDtos.UpdateProfileRequest;
import com.taskflow.auth.dto.AuthDtos.UserResponse;
import com.taskflow.auth.service.AuthService;
import com.taskflow.auth.service.AuthService.Session;
import com.taskflow.auth.service.ProfileService;
import com.taskflow.common.error.Exceptions.UnauthorizedException;
import com.taskflow.common.security.CurrentUser;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

/**
 * POST /api/auth/login, /refresh, /logout and GET /api/auth/me.
 * The access token is returned in the body (kept in memory by the client);
 * the refresh token only ever travels in an HttpOnly cookie.
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

	private final AuthService auth;
	private final ProfileService profile;
	private final RefreshCookies cookies;

	public AuthController(AuthService auth, ProfileService profile, RefreshCookies cookies) {
		this.auth = auth;
		this.profile = profile;
		this.cookies = cookies;
	}

	@PostMapping("/login")
	public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
		return withSession(auth.login(request.email(), request.password(), http.getRemoteAddr()));
	}

	@PostMapping("/refresh")
	public ResponseEntity<AuthResponse> refresh(HttpServletRequest http) {
		try {
			return withSession(auth.refresh(refreshCookie(http)));
		}
		catch (UnauthorizedException ex) {
			// Drop the dead cookie; the global handler renders the 401 body with this header.
			throw ex.withHeader(HttpHeaders.SET_COOKIE, cookies.clear().toString());
		}
	}

	@PostMapping("/logout")
	public ResponseEntity<Void> logout(HttpServletRequest http) {
		auth.logout(refreshCookie(http));
		return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, cookies.clear().toString()).build();
	}

	@GetMapping("/me")
	public UserResponse me(CurrentUser user) {
		return auth.currentUser(user.id());
	}

	/** Edit your own name and job title. */
	@PatchMapping("/me")
	public UserResponse updateProfile(@Valid @RequestBody UpdateProfileRequest request, CurrentUser user) {
		return profile.updateProfile(user.id(), request.fullName(), request.jobTitle());
	}

	/** Change your own password; every other session is signed out and this one gets a fresh session. */
	@PostMapping("/me/password")
	public ResponseEntity<AuthResponse> changePassword(@Valid @RequestBody ChangePasswordRequest request,
			CurrentUser user, HttpServletRequest http) {
		return withSession(profile.changePassword(user.id(), request.currentPassword(), request.newPassword(),
				http.getRemoteAddr()));
	}

	private ResponseEntity<AuthResponse> withSession(Session session) {
		AuthResponse body = AuthResponse.bearer(session.accessToken().value(), session.accessToken().expiresInSeconds(),
				session.user());
		return ResponseEntity.ok()
				.header(HttpHeaders.SET_COOKIE, cookies.issue(session.refreshToken().value(), session.refreshToken().ttl()).toString())
				.header(HttpHeaders.CACHE_CONTROL, "no-store")
				.body(body);
	}

	private String refreshCookie(HttpServletRequest http) {
		if (http.getCookies() == null) {
			return null;
		}
		for (var cookie : http.getCookies()) {
			if (cookies.name().equals(cookie.getName())) {
				return cookie.getValue();
			}
		}
		return null;
	}
}
