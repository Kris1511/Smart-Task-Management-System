package com.taskflow.auth.service;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.taskflow.auth.entity.RefreshToken.RevokedReason;
import com.taskflow.auth.entity.User;
import com.taskflow.auth.repository.UserRepository;
import com.taskflow.auth.service.RefreshTokenService.IssuedRefreshToken;
import com.taskflow.auth.service.RefreshTokenService.Rotation;
import com.taskflow.auth.dto.AuthDtos.UserResponse;
import com.taskflow.common.error.Exceptions.UnauthorizedException;
import com.taskflow.common.security.JwtTokenService;
import com.taskflow.common.security.JwtTokenService.IssuedToken;

/** Sign-in, session refresh, sign-out and "who am I". */
@Service
public class AuthService {

	/** Same message for unknown email, wrong password and disabled account (SRS §9). */
	static final String INVALID_CREDENTIALS = "Invalid email or password.";

	/**
	 * Compared against when the email is unknown, so the response time does not reveal
	 * whether an account exists. Lazily created with the configured encoder.
	 */
	private volatile String dummyHash;

	private final UserRepository users;
	private final PasswordEncoder passwordEncoder;
	private final JwtTokenService jwt;
	private final RefreshTokenService refreshTokens;
	private final LoginRateLimiter rateLimiter;

	public AuthService(UserRepository users, PasswordEncoder passwordEncoder, JwtTokenService jwt,
			RefreshTokenService refreshTokens, LoginRateLimiter rateLimiter) {
		this.users = users;
		this.passwordEncoder = passwordEncoder;
		this.jwt = jwt;
		this.refreshTokens = refreshTokens;
		this.rateLimiter = rateLimiter;
	}

	@Transactional
	public Session login(String email, String password, String clientIp) {
		String normalized = User.normalizeEmail(email);
		rateLimiter.checkAllowed(normalized, clientIp);

		User user = users.findByEmail(normalized).orElse(null);
		boolean passwordOk;
		if (user == null) {
			passwordEncoder.matches(password, dummyHash()); // same work as a real check; result ignored
			passwordOk = false;
		}
		else {
			passwordOk = passwordEncoder.matches(password, user.getPasswordHash());
		}

		if (user == null || !passwordOk || !user.isActive()) {
			rateLimiter.recordFailure(normalized, clientIp);
			throw new UnauthorizedException(INVALID_CREDENTIALS);
		}
		rateLimiter.recordSuccess(normalized);

		if (passwordEncoder.upgradeEncoding(user.getPasswordHash())) {
			user.setPasswordHash(passwordEncoder.encode(password));
		}
		IssuedRefreshToken refresh = refreshTokens.startSession(user.getId());
		return session(user, refresh);
	}

	@Transactional(noRollbackFor = UnauthorizedException.class)
	public Session refresh(String rawRefreshToken) {
		if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
			throw new UnauthorizedException("Your session has expired. Please sign in again.");
		}
		Rotation rotation = refreshTokens.rotate(rawRefreshToken);
		User user = users.findById(rotation.userId()).filter(User::isActive).orElse(null);
		if (user == null) {
			refreshTokens.revokeFamily(rotation.familyId(), RevokedReason.ADMIN);
			throw new UnauthorizedException("Your session has expired. Please sign in again.");
		}
		return session(user, rotation.token());
	}

	public void logout(String rawRefreshToken) {
		if (rawRefreshToken != null && !rawRefreshToken.isBlank()) {
			refreshTokens.revokeSession(rawRefreshToken);
		}
	}

	@Transactional(readOnly = true)
	public UserResponse currentUser(long userId) {
		return users.findById(userId)
				.filter(User::isActive)
				.map(UserResponse::from)
				.orElseThrow(() -> new UnauthorizedException("Your session has expired. Please sign in again."));
	}

	private Session session(User user, IssuedRefreshToken refresh) {
		IssuedToken access = jwt.issue(user.getId(), user.getRole());
		return new Session(access, refresh, UserResponse.from(user));
	}

	private String dummyHash() {
		String hash = dummyHash;
		if (hash == null) {
			hash = passwordEncoder.encode("timing-equalisation-only");
			dummyHash = hash;
		}
		return hash;
	}

	public record Session(IssuedToken accessToken, IssuedRefreshToken refreshToken, UserResponse user) {
	}
}
