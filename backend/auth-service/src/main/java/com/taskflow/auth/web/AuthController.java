package com.taskflow.auth.web;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.taskflow.auth.dto.AuthDtos.AuthResponse;
import com.taskflow.auth.dto.AuthDtos.ChangePasswordRequest;
import com.taskflow.auth.dto.AuthDtos.CodeRequest;
import com.taskflow.auth.dto.AuthDtos.LoginRequest;
import com.taskflow.auth.dto.AuthDtos.ResendCodeRequest;
import com.taskflow.auth.dto.AuthDtos.TwoFactorChallenge;
import com.taskflow.auth.dto.AuthDtos.UpdateProfileRequest;
import com.taskflow.auth.dto.AuthDtos.UserResponse;
import com.taskflow.auth.entity.TwoFactorCode.Purpose;
import com.taskflow.auth.service.AuthService;
import com.taskflow.auth.service.AuthService.CodeNeeded;
import com.taskflow.auth.service.AuthService.Outcome;
import com.taskflow.auth.service.AuthService.Session;
import com.taskflow.auth.service.ClientInfo;
import com.taskflow.auth.service.ProfileService;
import com.taskflow.auth.service.TwoFactorService;
import com.taskflow.common.error.Exceptions.UnauthorizedException;
import com.taskflow.common.security.CurrentUser;
import com.taskflow.common.security.JwtClaims;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

/**
 * POST /api/auth/login, /login/code, /refresh, /logout and GET /api/auth/me.
 * The access token is returned in the body (kept in memory by the client);
 * the refresh token only ever travels in an HttpOnly cookie.
 */
@Tag(name = "Signing in and your account")
@RestController
@RequestMapping("/api/auth")
public class AuthController {

	private final AuthService auth;
	private final ProfileService profile;
	private final TwoFactorService twoFactor;
	private final RefreshCookies cookies;

	public AuthController(AuthService auth, TwoFactorService twoFactor, ProfileService profile, RefreshCookies cookies) {
		this.auth = auth;
		this.twoFactor = twoFactor;
		this.profile = profile;
		this.cookies = cookies;
	}

	@Operation(summary = "Sign in",
			description = "Returns an access token and sets the cookie `taskflow_refresh`, which only `/api/auth` receives. "
				+ "With two-factor sign-in the answer is 202 instead: a code was sent by email, go on with "
				+ "`POST /api/auth/login/code`. After several failed attempts the answer is 429 for a while.")
	@ApiResponse(responseCode = "200", description = "Signed in", content = @Content(schema = @Schema(implementation = AuthResponse.class)))
	@ApiResponse(responseCode = "202", description = "A code is needed", content = @Content(schema = @Schema(implementation = TwoFactorChallenge.class)))
	@SecurityRequirements
	@PostMapping("/login")
	public ResponseEntity<?> login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
		Outcome outcome = auth.login(request.email(), request.password(), client(http));
		if (outcome instanceof CodeNeeded needed) {
			return ResponseEntity.accepted().header(HttpHeaders.CACHE_CONTROL, "no-store").body(twoFactor.send(needed.code()));
		}
		return withSession((Session) outcome);
	}

	@Operation(summary = "Sign in: enter the code",
			description = "Signs in like `POST /api/auth/login` does. A wrong code is 400 `WRONG_CODE`. After 400 `CODE_EXPIRED` only a new "
				+ "sign-in helps.")
	@SecurityRequirements
	@PostMapping("/login/code")
	public ResponseEntity<AuthResponse> loginCode(@Valid @RequestBody CodeRequest request, HttpServletRequest http) {
		return withSession(auth.completeLogin(request.challenge(), request.code(), client(http)));
	}

	@Operation(summary = "Sign in: send another code", description = "The code before is not valid any more. Possible after a minute, three times.")
	@SecurityRequirements
	@PostMapping("/login/code/resend")
	public TwoFactorChallenge resendLoginCode(@Valid @RequestBody ResendCodeRequest request) {
		return twoFactor.send(twoFactor.repeat(request.challenge(), Purpose.SIGN_IN));
	}

	@Operation(summary = "Get a new access token",
			description = "Needs the cookie from signing in, and no body. The cookie is replaced as well.")
	@SecurityRequirements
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

	@Operation(summary = "Sign out", description = "Ends the session of the cookie, in all tabs.")
	@SecurityRequirements
	@ApiResponse(responseCode = "204")
	@PostMapping("/logout")
	public ResponseEntity<Void> logout(HttpServletRequest http) {
		auth.logout(refreshCookie(http));
		return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, cookies.clear().toString()).build();
	}

	@Operation(summary = "Your account")
	@GetMapping("/me")
	public UserResponse me(CurrentUser user) {
		return auth.currentUser(user.id());
	}

	/** Edit your own name and job title. */
	@Operation(summary = "Change your name and job title")
	@PatchMapping("/me")
	public UserResponse updateProfile(@Valid @RequestBody UpdateProfileRequest request, CurrentUser user) {
		return profile.updateProfile(user.id(), request.fullName(), request.jobTitle());
	}

	/** Change your own password; every other session is signed out and this one gets a fresh session. */
	@Operation(summary = "Change your password", description = "Signs you out everywhere else.")
	@PostMapping("/me/password")
	public ResponseEntity<AuthResponse> changePassword(@Valid @RequestBody ChangePasswordRequest request,
			CurrentUser user, @Parameter(hidden = true) @AuthenticationPrincipal Jwt token, HttpServletRequest http) {
		return withSession(profile.changePassword(user.id(), request.currentPassword(), request.newPassword(),
				token.getClaimAsString(JwtClaims.SESSION), client(http)));
	}

	static ClientInfo client(HttpServletRequest http) {
		return new ClientInfo(http.getRemoteAddr(), http.getHeader(HttpHeaders.USER_AGENT));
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
