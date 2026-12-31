package com.taskflow.auth.service;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.taskflow.auth.dto.AuthDtos.UserResponse;
import com.taskflow.auth.entity.RefreshToken.RevokedReason;
import com.taskflow.auth.entity.User;
import com.taskflow.auth.repository.UserRepository;
import com.taskflow.auth.security.JwtTokenService;
import com.taskflow.auth.service.AuthService.Session;
import com.taskflow.auth.service.RefreshTokenService.IssuedRefreshToken;
import com.taskflow.common.audit.AuditAction;
import com.taskflow.common.audit.AuditTrail;
import com.taskflow.common.audit.AuditTrail.Subject;
import com.taskflow.common.error.Exceptions.BadRequestException;
import com.taskflow.common.error.Exceptions.UnauthorizedException;

/** The signed-in user's own profile and password. The user is always the one from the access token. */
@Service
public class ProfileService {

	static final String WRONG_PASSWORD = "Current password is incorrect.";

	private final UserRepository users;
	private final PasswordEncoder passwordEncoder;
	private final JwtTokenService jwt;
	private final RefreshTokenService refreshTokens;
	private final SignInHistory history;
	private final PasswordChanger passwords;
	private final LoginRateLimiter rateLimiter;
	private final AuditTrail audit;

	public ProfileService(UserRepository users, PasswordEncoder passwordEncoder, JwtTokenService jwt,
			RefreshTokenService refreshTokens, SignInHistory history, PasswordChanger passwords, LoginRateLimiter rateLimiter,
			AuditTrail audit) {
		this.users = users;
		this.passwordEncoder = passwordEncoder;
		this.jwt = jwt;
		this.refreshTokens = refreshTokens;
		this.history = history;
		this.passwords = passwords;
		this.rateLimiter = rateLimiter;
		this.audit = audit;
	}

	@Transactional
	public UserResponse updateProfile(long userId, String fullName, String jobTitle) {
		User user = activeUser(userId);
		UserChanges changes = new UserChanges(user);
		user.setFullName(fullName.trim());
		user.setJobTitle(jobTitle == null || jobTitle.isBlank() ? null : jobTitle.trim());
		User saved = users.saveAndFlush(user);
		changes.record(audit, userId);
		return UserResponse.from(saved);
	}

	/**
	 * Changes the password after checking the current one. Wrong guesses count towards the sign-in rate
	 * limit for the account. Every session is then signed out, and a fresh session is returned so the
	 * browser that made the change stays signed in.
	 *
	 * @param currentSession the session of the access token; may be null
	 */
	@Transactional
	public Session changePassword(long userId, String currentPassword, String newPassword, String currentSession, ClientInfo client) {
		User user = activeUser(userId);
		rateLimiter.checkAllowed(user.getEmail(), client.ipAddress());
		if (!passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
			rateLimiter.recordFailure(user.getEmail(), client.ipAddress());
			throw new BadRequestException(WRONG_PASSWORD).withFieldError("currentPassword", WRONG_PASSWORD);
		}
		try {
			PasswordPolicy.validate(newPassword);
		}
		catch (BadRequestException e) {
			throw e.withFieldError("newPassword", e.getMessage());
		}
		if (passwordEncoder.matches(newPassword, user.getPasswordHash())) {
			String message = "New password must be different from the current one.";
			throw new BadRequestException(message).withFieldError("newPassword", message);
		}
		IssuedRefreshToken refresh = refreshTokens.startSession(userId);
		history.continueAs(userId, currentSession, refresh.sessionId(), client);
		passwords.change(user, newPassword, RevokedReason.PASSWORD_CHANGED, refresh.sessionId());
		audit.record(AuditAction.PASSWORD_CHANGED, userId, Subject.user(userId, user.getFullName()));
		return new Session(jwt.issue(user.getId(), user.getRole(), refresh.sessionId()), refresh, UserResponse.from(user));
	}

	private User activeUser(long userId) {
		return users.findById(userId)
				.filter(User::isActive)
				.orElseThrow(() -> new UnauthorizedException("Your session has expired. Please sign in again."));
	}
}
