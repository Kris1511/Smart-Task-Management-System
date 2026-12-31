package com.taskflow.auth.service;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.taskflow.auth.dto.AuthDtos.UserResponse;
import com.taskflow.auth.entity.TwoFactorCode;
import com.taskflow.auth.entity.TwoFactorCode.Purpose;
import com.taskflow.auth.entity.User;
import com.taskflow.auth.repository.UserRepository;
import com.taskflow.auth.service.TwoFactorService.NewCode;
import com.taskflow.common.audit.AuditAction;
import com.taskflow.common.audit.AuditTrail;
import com.taskflow.common.audit.AuditTrail.Subject;
import com.taskflow.common.error.ApiException;
import com.taskflow.common.error.Exceptions.BadRequestException;
import com.taskflow.common.error.Exceptions.ConflictException;
import com.taskflow.common.error.Exceptions.NotFoundException;
import com.taskflow.common.error.Exceptions.UnauthorizedException;

/** Turning two-factor sign-in on and off. */
@Service
public class TwoFactorSettingsService {

	private final UserRepository users;
	private final TwoFactorService twoFactor;
	private final PasswordEncoder passwordEncoder;
	private final LoginRateLimiter rateLimiter;
	private final AccountMailer mailer;
	private final AuditTrail audit;

	public TwoFactorSettingsService(UserRepository users, TwoFactorService twoFactor, PasswordEncoder passwordEncoder,
			LoginRateLimiter rateLimiter, AccountMailer mailer, AuditTrail audit) {
		this.users = users;
		this.twoFactor = twoFactor;
		this.passwordEncoder = passwordEncoder;
		this.rateLimiter = rateLimiter;
		this.mailer = mailer;
		this.audit = audit;
	}

	/** First step: a code, to be sure that the emails arrive. Otherwise the person could lock themselves out. */
	@Transactional
	public NewCode requestCode(long userId) {
		User user = activeUser(userId);
		if (user.isTwoFactorEnabled()) {
			throw new ConflictException("Two-factor sign-in is on already.");
		}
		return twoFactor.create(user, Purpose.ENABLE, null);
	}

	/** Second step. {@code noRollbackFor}: a wrong code must be counted. */
	@Transactional(noRollbackFor = ApiException.class)
	public UserResponse enable(long userId, String challenge, String code) {
		TwoFactorCode waiting = twoFactor.waiting(challenge, Purpose.ENABLE);
		if (waiting.getUserId() != userId) {
			throw TwoFactorService.expired(Purpose.ENABLE);
		}
		User user = activeUser(userId);
		if (!twoFactor.accept(waiting, challenge, code)) {
			throw twoFactor.rejection(waiting);
		}
		if (!user.isTwoFactorEnabled()) {
			user.setTwoFactorEnabled(true);
			audit.record(AuditAction.TWO_FACTOR_ENABLED, userId, Subject.user(userId, user.getFullName()));
		}
		return UserResponse.from(users.saveAndFlush(user));
	}

	/** With the password, so that an unattended computer is not enough. Wrong ones count as failed sign-ins. */
	@Transactional
	public UserResponse disable(long userId, String password, ClientInfo client) {
		User user = activeUser(userId);
		rateLimiter.checkAllowed(user.getEmail(), client.ipAddress());
		if (!passwordEncoder.matches(password, user.getPasswordHash())) {
			rateLimiter.recordFailure(user.getEmail(), client.ipAddress());
			throw new BadRequestException(ProfileService.WRONG_PASSWORD).withFieldError("password", ProfileService.WRONG_PASSWORD);
		}
		return disable(user, userId);
	}

	/** By an administrator, for somebody who cannot get the codes any more. */
	@Transactional
	public UserResponse disableFor(long userId, long administratorId) {
		return disable(users.findById(userId).orElseThrow(() -> new NotFoundException("User " + userId + " was not found.")),
				administratorId);
	}

	private UserResponse disable(User user, long actorUserId) {
		if (user.isTwoFactorEnabled()) {
			user.setTwoFactorEnabled(false);
			users.saveAndFlush(user);
			twoFactor.discardAll(user.getId());
			audit.record(AuditAction.TWO_FACTOR_DISABLED, actorUserId, Subject.user(user.getId(), user.getFullName()));
			mailer.twoFactorOff(user);
		}
		return UserResponse.from(user);
	}

	private User activeUser(long userId) {
		return users.findById(userId).filter(User::isActive)
				.orElseThrow(() -> new UnauthorizedException("Your session has expired. Please sign in again."));
	}
}
