package com.taskflow.auth.web;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.taskflow.auth.dto.AuthDtos.CodeRequest;
import com.taskflow.auth.dto.AuthDtos.ConfirmPasswordRequest;
import com.taskflow.auth.dto.AuthDtos.ResendCodeRequest;
import com.taskflow.auth.dto.AuthDtos.SessionResponse;
import com.taskflow.auth.dto.AuthDtos.SignInResponse;
import com.taskflow.auth.dto.AuthDtos.TwoFactorChallenge;
import com.taskflow.auth.dto.AuthDtos.UserResponse;
import com.taskflow.auth.entity.TwoFactorCode.Purpose;
import com.taskflow.auth.service.SessionService;
import com.taskflow.auth.service.SignInHistory;
import com.taskflow.auth.service.TwoFactorService;
import com.taskflow.auth.service.TwoFactorSettingsService;
import com.taskflow.common.security.CurrentUser;
import com.taskflow.common.security.JwtClaims;
import com.taskflow.common.web.PageResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

/** /api/auth/me — how safe your own account is: two-factor sign-in, where you are signed in, and who tried to. */
@Tag(name = "Signing in and your account")
@RestController
@RequestMapping("/api/auth/me")
public class AccountSecurityController {

	private final TwoFactorService codes;
	private final TwoFactorSettingsService twoFactor;
	private final SessionService sessions;
	private final SignInHistory history;

	public AccountSecurityController(TwoFactorService codes, TwoFactorSettingsService twoFactor, SessionService sessions,
			SignInHistory history) {
		this.codes = codes;
		this.twoFactor = twoFactor;
		this.sessions = sessions;
		this.history = history;
	}

	@Operation(summary = "Two-factor sign-in: ask for a code to turn it on",
			description = "The code comes by email. 409 `EMAIL_NOT_SET_UP` if TaskFlow cannot send emails.")
	@PostMapping("/two-factor/code")
	public TwoFactorChallenge requestCode(CurrentUser user) {
		return codes.send(twoFactor.requestCode(user.id()));
	}

	@Operation(summary = "Two-factor sign-in: send another code")
	@PostMapping("/two-factor/code/resend")
	public TwoFactorChallenge resendCode(@Valid @RequestBody ResendCodeRequest request) {
		return codes.send(codes.repeat(request.challenge(), Purpose.ENABLE));
	}

	@Operation(summary = "Two-factor sign-in: turn it on", description = "With the code. From then on every sign-in needs one.")
	@PutMapping("/two-factor")
	public UserResponse enableTwoFactor(@Valid @RequestBody CodeRequest request, CurrentUser user) {
		return twoFactor.enable(user.id(), request.challenge(), request.code());
	}

	@Operation(summary = "Two-factor sign-in: turn it off", description = "With your password.")
	@PostMapping("/two-factor/disable")
	public UserResponse disableTwoFactor(@Valid @RequestBody ConfirmPasswordRequest request, CurrentUser user,
			HttpServletRequest http) {
		return twoFactor.disable(user.id(), request.password(), AuthController.client(http));
	}

	@Operation(summary = "Where you are signed in", description = "The session that asks comes first.")
	@GetMapping("/sessions")
	public List<SessionResponse> sessions(CurrentUser user, @Parameter(hidden = true) @AuthenticationPrincipal Jwt token) {
		return sessions.list(user.id(), sessionOf(token));
	}

	@Operation(summary = "End one of your sessions", description = "Takes effect at once.")
	@ApiResponse(responseCode = "204")
	@DeleteMapping("/sessions/{sessionId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void endSession(@PathVariable String sessionId, CurrentUser user) {
		sessions.end(user.id(), sessionId);
	}

	@Operation(summary = "End all your other sessions")
	@ApiResponse(responseCode = "204")
	@DeleteMapping("/sessions")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void endOtherSessions(CurrentUser user, @Parameter(hidden = true) @AuthenticationPrincipal Jwt token) {
		sessions.endOthers(user.id(), sessionOf(token));
	}

	@Operation(summary = "Sign-ins to your account", description = "Newest first, also the failed ones. Kept for 180 days.")
	@GetMapping("/sign-ins")
	public PageResponse<SignInResponse> signIns(@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size, CurrentUser user,
			@Parameter(hidden = true) @AuthenticationPrincipal Jwt token) {
		return history.of(user.id(), sessionOf(token), page, size);
	}

	/** Null for a token issued before sessions had an ID. */
	private static String sessionOf(Jwt token) {
		return token.getClaimAsString(JwtClaims.SESSION);
	}
}
