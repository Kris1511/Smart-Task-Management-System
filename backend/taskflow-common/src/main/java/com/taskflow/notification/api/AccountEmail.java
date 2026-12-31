package com.taskflow.notification.api;

import java.time.Instant;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * An email about somebody's account. Unlike a notification it cannot be switched off, and its text is not stored: some
 * contain a secret.
 *
 * @param secret     the code or the reset token; null for the kinds that have none
 * @param validUntil until when the secret is valid, or the email is of use. It is not sent later
 */
public record AccountEmail(
		@NotNull Kind kind,
		long userId,
		@NotBlank @Email @Size(max = 254) String address,
		@NotBlank @Size(max = 100) String fullName,
		@Size(max = 100) String secret,
		@NotNull Instant validUntil) {

	public enum Kind {
		/** The code that completes a sign-in. */
		SIGN_IN_CODE,
		/** The code that proves, before two-factor sign-in is turned on, that the person gets these emails. */
		TWO_FACTOR_CODE,
		/** The link to choose a new password. */
		PASSWORD_RESET,
		/** Tells the owner of the account, in case it was somebody else. */
		PASSWORD_CHANGED,
		TWO_FACTOR_OFF
	}

	/** Without the secret and the address, so that neither can end up in a log file. */
	@Override
	public String toString() {
		return "AccountEmail[kind=" + kind + ", userId=" + userId + "]";
	}
}
