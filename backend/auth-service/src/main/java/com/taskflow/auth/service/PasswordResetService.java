package com.taskflow.auth.service;

import java.time.Clock;
import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.taskflow.auth.entity.PasswordResetToken;
import com.taskflow.auth.entity.RefreshToken.RevokedReason;
import com.taskflow.auth.entity.User;
import com.taskflow.auth.repository.PasswordResetTokenRepository;
import com.taskflow.auth.repository.UserRepository;
import com.taskflow.auth.security.AuthSecurityProperties;
import com.taskflow.auth.service.AuthErrors.InvalidResetLinkException;
import com.taskflow.common.audit.AuditAction;
import com.taskflow.common.audit.AuditTrail;
import com.taskflow.common.audit.AuditTrail.Subject;
import com.taskflow.common.error.Exceptions.BadRequestException;
import com.taskflow.common.error.Exceptions.ServiceUnavailableException;
import com.taskflow.common.error.Exceptions.TooManyRequestsException;
import com.taskflow.common.limit.RateLimiter;
import com.taskflow.notification.api.AccountEmail;
import com.taskflow.notification.api.AccountEmail.Kind;

/** A new password for somebody who has forgotten theirs, through a link sent to the address of the account. */
@Service
public class PasswordResetService {

	private static final Logger log = LoggerFactory.getLogger(PasswordResetService.class);

	private final UserRepository users;
	private final PasswordResetTokenRepository tokens;
	private final PasswordChanger passwords;
	private final AccountMailer mailer;
	private final RateLimiter limiter;
	private final LoginRateLimiter signInLimiter;
	private final AuthSecurityProperties.PasswordReset settings;
	private final AuditTrail audit;
	private final TransactionTemplate transaction;
	private final Clock clock;

	public PasswordResetService(UserRepository users, PasswordResetTokenRepository tokens, PasswordChanger passwords,
			AccountMailer mailer, RateLimiter limiter, LoginRateLimiter signInLimiter, AuthSecurityProperties properties,
			AuditTrail audit, PlatformTransactionManager transactions, Clock clock) {
		this.users = users;
		this.tokens = tokens;
		this.passwords = passwords;
		this.mailer = mailer;
		this.limiter = limiter;
		this.signInLimiter = signInLimiter;
		this.settings = properties.passwordReset();
		this.audit = audit;
		this.transaction = new TransactionTemplate(transactions);
		this.clock = clock;
	}

	/**
	 * Sends a link if the address belongs to an active account. Nothing the caller sees depends on that, not even the time it
	 * takes: the account is looked up in the background.
	 */
	public void requestLink(String email) {
		mailer.requireAvailable();
		String address = User.normalizeEmail(email);
		long wait = limiter.use("password-reset:" + Secrets.sha256(address), settings.maxRequests(), settings.window());
		if (wait > 0) {
			throw new TooManyRequestsException("A link was requested for this address several times already. Please look for the "
					+ "email, also in the spam folder, or try again later.", wait);
		}
		if (!mailer.inBackground("a link to choose a new password", () -> sendLink(address))) {
			throw new ServiceUnavailableException();
		}
	}

	private void sendLink(String address) {
		AccountEmail email = transaction.execute(status -> users.findByEmail(address).filter(User::isActive).map(this::createLink).orElse(null));
		if (email == null) {
			log.debug("A link was requested for an address without an active account");
			return;
		}
		mailer.send(email);
	}

	private AccountEmail createLink(User user) {
		Instant now = Instant.now(clock);
		Instant expiry = now.plus(settings.linkTtl());
		String token = Secrets.randomToken();
		tokens.save(new PasswordResetToken(user.getId(), Secrets.sha256(token), now, expiry));
		audit.record(AuditAction.PASSWORD_RESET_REQUESTED, null, Subject.user(user.getId(), user.getFullName()));
		return new AccountEmail(Kind.PASSWORD_RESET, user.getId(), user.getEmail(), user.getFullName(), token, expiry);
	}

	/** Sets the password; the link and all others of the account are worthless afterwards. Two-factor sign-in stays on. */
	@Transactional
	public void choosePassword(String token, String newPassword) {
		try {
			PasswordPolicy.validate(newPassword); // first: a refused password must not use up the link
		}
		catch (BadRequestException e) {
			throw e.withFieldError("password", e.getMessage());
		}
		PasswordResetToken link = tokens.findByTokenHashForUpdate(Secrets.sha256(token))
				.filter(t -> !t.isExpired(Instant.now(clock))).orElseThrow(InvalidResetLinkException::new);
		User user = users.findById(link.getUserId()).filter(User::isActive).orElseThrow(InvalidResetLinkException::new);
		passwords.change(user, newPassword, RevokedReason.PASSWORD_CHANGED, null);
		signInLimiter.recordSuccess(user.getEmail()); // failed attempts with the forgotten password no longer count
		audit.record(AuditAction.PASSWORD_RESET_BY_EMAIL, user.getId(), Subject.user(user.getId(), user.getFullName()));
	}
}
