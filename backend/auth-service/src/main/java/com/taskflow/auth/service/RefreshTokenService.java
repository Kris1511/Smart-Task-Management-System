package com.taskflow.auth.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.taskflow.auth.entity.RefreshToken;
import com.taskflow.auth.entity.RefreshToken.RevokedReason;
import com.taskflow.auth.entity.User;
import com.taskflow.auth.repository.RefreshTokenRepository;
import com.taskflow.auth.repository.RefreshTokenRepository.OpenSession;
import com.taskflow.auth.repository.UserRepository;
import com.taskflow.auth.security.AuthSecurityProperties;
import com.taskflow.common.audit.AuditAction;
import com.taskflow.common.audit.AuditTrail;
import com.taskflow.common.audit.AuditTrail.Subject;
import com.taskflow.common.error.Exceptions.UnauthorizedException;
import com.taskflow.common.security.RevokedSessions;

/**
 * Rotating refresh tokens with reuse detection:
 * <ul>
 * <li>each refresh revokes the presented token and issues a new one in the same family;</li>
 * <li>presenting an already-rotated token (outside a short grace period for parallel tabs) is treated
 * as theft and revokes the whole family, signing that session out everywhere.</li>
 * </ul>
 * Only SHA-256 hashes are stored. When a session ends, {@link RevokedSessions} makes its access tokens useless as well.
 */
@Service
public class RefreshTokenService {

	private static final Logger log = LoggerFactory.getLogger(RefreshTokenService.class);
	private static final String INVALID_SESSION = "Your session has expired. Please sign in again.";

	private final RefreshTokenRepository tokens;
	private final AuthSecurityProperties.Refresh settings;
	private final Duration accessTokenTtl;
	private final SignInHistory history;
	private final RevokedSessions revokedSessions;
	private final UserRepository users;
	private final AuditTrail audit;
	private final Clock clock;

	public RefreshTokenService(RefreshTokenRepository tokens, AuthSecurityProperties properties, SignInHistory history,
			RevokedSessions revokedSessions, UserRepository users, AuditTrail audit, Clock clock) {
		this.tokens = tokens;
		this.settings = properties.refresh();
		this.accessTokenTtl = properties.jwt().accessTokenTtl();
		this.history = history;
		this.revokedSessions = revokedSessions;
		this.users = users;
		this.audit = audit;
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
		RefreshToken current = tokens.findByTokenHashForUpdate(Secrets.sha256(rawToken))
				.orElseThrow(() -> new UnauthorizedException(INVALID_SESSION));

		if (current.isRevoked()) {
			boolean recentRotation = current.getRevokedReason() == RevokedReason.ROTATED
					&& Duration.between(current.getRevokedAt(), now).compareTo(settings.rotationGrace()) <= 0;
			if (!recentRotation) {
				if (current.getRevokedReason() == RevokedReason.ROTATED) {
					log.warn("Refresh token reuse detected for user {}; revoking session family", current.getUserId());
					revokeSessions(List.of(current.getFamilyId()), RevokedReason.REUSE_DETECTED);
					record(AuditAction.SESSION_REUSED, null, current.getUserId());
				}
				throw new UnauthorizedException(INVALID_SESSION);
			}
			// Parallel refresh from another tab within the grace period: issue a sibling token, unless the session has ended since.
			if (!tokens.existsByFamilyIdAndRevokedAtIsNull(current.getFamilyId())) {
				throw new UnauthorizedException(INVALID_SESSION);
			}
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
		revokeSessions(List.of(familyId), reason);
	}

	/** Sign-out: revokes the presented token's session family. Unknown tokens are ignored. */
	@Transactional
	public void revokeSession(String rawToken) {
		tokens.findByTokenHashForUpdate(Secrets.sha256(rawToken)).ifPresent(token -> {
			if (revokeSessions(List.of(token.getFamilyId()), RevokedReason.LOGOUT) > 0) {
				record(AuditAction.SIGNED_OUT, token.getUserId(), token.getUserId());
			}
		});
	}

	private void record(AuditAction action, Long actorUserId, long userId) {
		audit.record(action, actorUserId, Subject.user(userId, users.findById(userId).map(User::getFullName).orElse(null)));
	}

	/** Signs a user out of every session (deactivation, role change, new password). @param keep one that goes on; may be null */
	@Transactional
	public void revokeAllForUser(long userId, RevokedReason reason, String keep) {
		revokeSessions(tokens.findOpenSessions(userId, Instant.now(clock)).stream().map(OpenSession::getId)
				.filter(id -> !id.equals(keep)).toList(), reason);
	}

	/** Returns how many tokens were still valid. */
	@Transactional(propagation = Propagation.MANDATORY)
	public int revokeSessions(List<String> sessionIds, RevokedReason reason) {
		if (sessionIds.isEmpty()) {
			return 0;
		}
		int revoked = tokens.revokeFamilies(sessionIds, Instant.now(clock), reason);
		history.ended(sessionIds, reason);
		TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
			@Override
			public void afterCommit() {
				revokedSessions.add(sessionIds, accessTokenTtl);
			}
		});
		return revoked;
	}

	private IssuedRefreshToken create(long userId, String familyId, Instant now) {
		String raw = Secrets.randomToken();
		Instant expiresAt = now.plus(settings.ttl());
		tokens.save(new RefreshToken(userId, Secrets.sha256(raw), familyId, now, expiresAt));
		return new IssuedRefreshToken(raw, settings.ttl(), familyId);
	}

	/** @param sessionId not secret, unlike the value */
	public record IssuedRefreshToken(String value, Duration ttl, String sessionId) {
	}

	public record Rotation(long userId, String familyId, IssuedRefreshToken token) {
	}
}
