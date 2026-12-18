package com.taskflow.auth.service;

import java.nio.charset.StandardCharsets;

import com.taskflow.common.error.Exceptions.BadRequestException;

/**
 * Password rules shared by user creation, admin reset and bootstrap.
 * BCrypt only uses the first 72 bytes, so longer input is rejected instead of silently truncated.
 */
public final class PasswordPolicy {

	public static final int MIN_LENGTH = 8;
	public static final int MAX_LENGTH = 64;
	private static final int BCRYPT_MAX_BYTES = 72;

	private PasswordPolicy() {
	}

	public static void validate(String password) {
		if (password == null || password.isBlank()) {
			throw new BadRequestException("Password is required.");
		}
		if (password.length() < MIN_LENGTH || password.length() > MAX_LENGTH) {
			throw new BadRequestException("Password must be " + MIN_LENGTH + "–" + MAX_LENGTH + " characters.");
		}
		if (password.getBytes(StandardCharsets.UTF_8).length > BCRYPT_MAX_BYTES) {
			throw new BadRequestException("Password is too long.");
		}
		if (password.chars().allMatch(Character::isLetter) || password.chars().allMatch(Character::isDigit)) {
			throw new BadRequestException("Password must mix letters with numbers or symbols.");
		}
	}
}
