package com.taskflow.auth.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.taskflow.auth.repository.PasswordResetTokenRepository;
import com.taskflow.auth.repository.RefreshTokenRepository;
import com.taskflow.auth.repository.SignInRepository;
import com.taskflow.auth.repository.TwoFactorCodeRepository;
import com.taskflow.auth.security.AuthSecurityProperties;

/** Deletes what is of no use any more: expired sessions, codes and links, and sign-ins older than they are kept. */
@Service
public class AccountCleanup {

	private final RefreshTokenRepository refreshTokens;
	private final TwoFactorCodeRepository codes;
	private final PasswordResetTokenRepository resetTokens;
	private final SignInRepository signIns;
	private final AuthSecurityProperties settings;
	private final Clock clock;

	public AccountCleanup(RefreshTokenRepository refreshTokens, TwoFactorCodeRepository codes,
			PasswordResetTokenRepository resetTokens, SignInRepository signIns, AuthSecurityProperties settings, Clock clock) {
		this.refreshTokens = refreshTokens;
		this.codes = codes;
		this.resetTokens = resetTokens;
		this.signIns = signIns;
		this.settings = settings;
		this.clock = clock;
	}

	/** Returns how many rows were deleted. */
	@Transactional
	public int run() {
		Instant now = Instant.now(clock);
		return refreshTokens.deleteExpiredBefore(now)
				+ codes.deleteExpiredBefore(now.minus(Duration.ofHours(1))) // still counted by the limit of codes per hour
				+ resetTokens.deleteExpiredBefore(now)
				+ signIns.deleteOlderThan(now.minus(settings.signInHistory().keep()));
	}
}
