package com.taskflow.auth.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.taskflow.auth.entity.RefreshToken;
import com.taskflow.auth.entity.RefreshToken.RevokedReason;
import com.taskflow.auth.repository.RefreshTokenRepository;
import com.taskflow.auth.security.AuthSecurityProperties;
import com.taskflow.common.error.Exceptions.UnauthorizedException;

/**
 * Rotating refresh tokens with reuse detection:
 * <ul>
 * <li>each refresh revokes the presented token and issues a new one in the same family;</li>
 * <li>presenting an already-rotated token (outside a short grace period for parallel tabs) is treated
 * as theft and revokes the whole family, signing that session out everywhere.</li>
 * </ul>
 * Only SHA-256 hashes are stored.
 */
@Service
public class RefreshTokenService {

	private static final Logger log = LoggerFactory.getLogger(RefreshTokenService.class);
	private static final String INVALID_SESSION = "Your session has expired. Please sign in again.";

	private final SecureRandom random = new SecureRandom();
	private final RefreshTokenRepository tokens;
	private final AuthSecurityProperties.Refresh settings;
	private final Clock clock;

	public RefreshTokenService(RefreshTokenRepository tokens, AuthSecurityProperties properties, Clock clock) {
		this.tokens = tokens;
		this.settings = properties.refresh();
		this.clock = clock;
	}

	/** Starts a new session family for a fresh sign-in. */
	@Transactional
	public IssuedRefreshToken startSession(long userId) {
		Instant now = Instant.now(clock);
		tokens.deleteExpiredForUser(userId, now);
		return create(userId, UUID.randomUUID().toString(), now);
	}

	/**
	 * Exchanges a raw refresh token for a new one. {@code noRollbackFor}: when reuse is detected the
	 * family revocation must be committed even though the call ends with a 401.
	 */
	@Transactional(noRollbackFor = UnauthorizedException.class)
	public Rotation rotate(String rawToken) {
		Instant now = Instant.now(clock);
		RefreshToken current = tokens.findByTokenHashForUpdate(hash(rawToken))
				.orElseThrow(() -> new UnauthorizedException(INVALID_SESSION));

		if (current.isRevoked()) {
			boolean recentRotation = current.getRevokedReason() == RevokedReason.ROTATED
					&& Duration.between(current.getRevokedAt(), now).compareTo(settings.rotationGrace()) <= 0;
			if (!recentRotation) {
				if (current.getRevokedReason() == RevokedReason.ROTATED) {
					log.warn("Refresh token reuse detected for user {}; revoking session family", current.getUserId());
					tokens.revokeFamily(current.getFamilyId(), now, RevokedReason.REUSE_DETECTED);
				}
				throw new UnauthorizedException(INVALID_SESSION);
			}
			// Parallel refresh from another tab within the grace period: issue a sibling token.
		}
		if (current.isExpired(now)) {
			throw new UnauthorizedException(INVALID_SESSION);
		}

		current.revoke(now, RevokedReason.ROTATED);
		IssuedRefreshToken next = create(current.getUserId(), current.getFamilyId(), now);
		return new Rotation(current.getUserId(), current.getFamilyId(), next);
	}

	/** Undoes a rotation that cannot be completed (e.g. the user was deactivated). */
	@Transactional(propagation = Propagation.MANDATORY)
	public void revokeFamily(String familyId, RevokedReason reason) {
		tokens.revokeFamily(familyId, Instant.now(clock), reason);
	}

	/** Sign-out: revokes the presented token's session family. Unknown tokens are ignored. */
	@Transactional
	public void revokeSession(String rawToken) {
		tokens.findByTokenHashForUpdate(hash(rawToken))
				.ifPresent(token -> tokens.revokeFamily(token.getFamilyId(), Instant.now(clock), RevokedReason.LOGOUT));
	}

	/** Signs a user out of every session (deactivation, role change, password reset). */
	@Transactional
	public void revokeAllForUser(long userId, RevokedReason reason) {
		tokens.revokeAllForUser(userId, Instant.now(clock), reason);
	}

	private IssuedRefreshToken create(long userId, String familyId, Instant now) {
		byte[] bytes = new byte[32];
		random.nextBytes(bytes);
		String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
		Instant expiresAt = now.plus(settings.ttl());
		tokens.save(new RefreshToken(userId, hash(raw), familyId, now, expiresAt));
		return new IssuedRefreshToken(raw, settings.ttl());
	}

	static String hash(String raw) {
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(digest);
		}
		catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException("SHA-256 not available", ex);
		}
	}

	public record IssuedRefreshToken(String value, Duration ttl) {
	}

	public record Rotation(long userId, String familyId, IssuedRefreshToken token) {
	}
}
