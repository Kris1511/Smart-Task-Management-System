package com.taskflow.auth.service;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.taskflow.auth.dto.AuthDtos.UserResponse;
import com.taskflow.auth.entity.RefreshToken.RevokedReason;
import com.taskflow.auth.entity.SignIn.Result;
import com.taskflow.auth.entity.TwoFactorCode;
import com.taskflow.auth.entity.TwoFactorCode.Purpose;
import com.taskflow.auth.entity.User;
import com.taskflow.auth.repository.UserRepository;
import com.taskflow.auth.security.JwtTokenService;
import com.taskflow.auth.security.JwtTokenService.IssuedToken;
import com.taskflow.auth.service.RefreshTokenService.IssuedRefreshToken;
import com.taskflow.auth.service.RefreshTokenService.Rotation;
import com.taskflow.auth.service.TwoFactorService.NewCode;
import com.taskflow.common.audit.AuditAction;
import com.taskflow.common.audit.AuditTrail;
import com.taskflow.common.audit.AuditTrail.Subject;
import com.taskflow.common.error.ApiException;
import com.taskflow.common.error.Exceptions.UnauthorizedException;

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
	private final TwoFactorService twoFactor;
	private final SignInHistory history;
	private final LoginRateLimiter rateLimiter;
	private final AuditTrail audit;

	public AuthService(UserRepository users, PasswordEncoder passwordEncoder, JwtTokenService jwt,
			RefreshTokenService refreshTokens, TwoFactorService twoFactor, SignInHistory history, LoginRateLimiter rateLimiter,
			AuditTrail audit) {
		this.users = users;
		this.passwordEncoder = passwordEncoder;
		this.jwt = jwt;
		this.refreshTokens = refreshTokens;
		this.twoFactor = twoFactor;
		this.history = history;
		this.rateLimiter = rateLimiter;
		this.audit = audit;
	}

	/** Either a session or, with two-factor sign-in, a code that must be entered first. */
	public sealed interface Outcome permits Session, CodeNeeded {
	}

	/** @param code to be sent now, see {@link TwoFactorService#send} */
	public record CodeNeeded(NewCode code) implements Outcome {
	}

	/** {@code noRollbackFor}: a failed attempt changes nothing but must be recorded. */
	@Transactional(noRollbackFor = ApiException.class)
	public Outcome login(String email, String password, ClientInfo client) {
		String normalized = User.normalizeEmail(email);
		rateLimiter.checkAllowed(normalized, client.ipAddress());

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
			rateLimiter.recordFailure(normalized, client.ipAddress());
			audit.record(AuditAction.SIGN_IN_FAILED, null, user == null ? Subject.UNKNOWN_USER : subject(user));
			if (user != null) {
				history.attempt(user.getId(), passwordOk ? Result.ACCOUNT_INACTIVE : Result.WRONG_PASSWORD, client);
			}
			throw new UnauthorizedException(INVALID_CREDENTIALS);
		}
		if (passwordEncoder.upgradeEncoding(user.getPasswordHash())) {
			user.setPasswordHash(passwordEncoder.encode(password));
		}
		if (user.isTwoFactorEnabled()) {
			// Failed attempts are not forgotten yet: otherwise the right password would allow any number of codes to be tried.
			long attempt = history.attempt(user.getId(), Result.CODE_NOT_ENTERED, client);
			return new CodeNeeded(twoFactor.create(user, Purpose.SIGN_IN, attempt));
		}
		rateLimiter.recordSuccess(normalized);
		IssuedRefreshToken refresh = refreshTokens.startSession(user.getId());
		history.signedIn(user.getId(), refresh.sessionId(), client);
		audit.record(AuditAction.SIGNED_IN, user.getId(), subject(user));
		return session(user, refresh);
	}

	/** The second step with two-factor sign-in. {@code noRollbackFor}: a wrong code must be counted and recorded. */
	@Transactional(noRollbackFor = ApiException.class)
	public Session completeLogin(String challenge, String code, ClientInfo client) {
		TwoFactorCode waiting = twoFactor.waiting(challenge, Purpose.SIGN_IN);
		User user = users.findById(waiting.getUserId()).filter(u -> u.isActive() && u.isTwoFactorEnabled())
				.orElseThrow(() -> TwoFactorService.expired(Purpose.SIGN_IN));
		rateLimiter.checkAllowed(user.getEmail(), client.ipAddress());
		Long attempt = waiting.getSignInId();
		if (!twoFactor.accept(waiting, challenge, code)) {
			rateLimiter.recordFailure(user.getEmail(), client.ipAddress());
			history.wrongCode(attempt);
			audit.record(AuditAction.SIGN_IN_FAILED, null, subject(user), null, Result.WRONG_CODE.name());
			throw twoFactor.rejection(waiting);
		}
		rateLimiter.recordSuccess(user.getEmail());
		IssuedRefreshToken refresh = refreshTokens.startSession(user.getId());
		history.completed(attempt, user.getId(), refresh.sessionId(), client);
		audit.record(AuditAction.SIGNED_IN, user.getId(), subject(user));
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
		IssuedToken access = jwt.issue(user.getId(), user.getRole(), refresh.sessionId());
		return new Session(access, refresh, UserResponse.from(user));
	}

	private static Subject subject(User user) {
		return Subject.user(user.getId(), user.getFullName());
	}

	private String dummyHash() {
		String hash = dummyHash;
		if (hash == null) {
			hash = passwordEncoder.encode("timing-equalisation-only");
			dummyHash = hash;
		}
		return hash;
	}

	public record Session(IssuedToken accessToken, IssuedRefreshToken refreshToken, UserResponse user) implements Outcome {
	}
}
