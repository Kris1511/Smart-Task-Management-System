package com.taskflow.auth.service;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.taskflow.auth.entity.RefreshToken.RevokedReason;
import com.taskflow.auth.entity.User;
import com.taskflow.auth.repository.PasswordResetTokenRepository;
import com.taskflow.auth.repository.UserRepository;

/** What a new password always brings with it, whoever sets it. */
@Component
class PasswordChanger {

	private final UserRepository users;
	private final PasswordEncoder passwordEncoder;
	private final PasswordResetTokenRepository resetTokens;
	private final TwoFactorService twoFactor;
	private final RefreshTokenService refreshTokens;
	private final AccountMailer mailer;

	PasswordChanger(UserRepository users, PasswordEncoder passwordEncoder, PasswordResetTokenRepository resetTokens,
			TwoFactorService twoFactor, RefreshTokenService refreshTokens, AccountMailer mailer) {
		this.users = users;
		this.passwordEncoder = passwordEncoder;
		this.resetTokens = resetTokens;
		this.twoFactor = twoFactor;
		this.refreshTokens = refreshTokens;
		this.mailer = mailer;
	}

	/**
	 * Stores the password, which has been checked, ends the sessions and everything else the old one opened the door to, and
	 * tells the owner by email.
	 *
	 * @param keepSession the only session that goes on; null = none
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	void change(User user, String newPassword, RevokedReason reason, String keepSession) {
		user.setPasswordHash(passwordEncoder.encode(newPassword));
		users.saveAndFlush(user);
		resetTokens.deleteForUser(user.getId());
		twoFactor.discardAll(user.getId());
		refreshTokens.revokeAllForUser(user.getId(), reason, keepSession);
		mailer.passwordChanged(user);
	}
}
