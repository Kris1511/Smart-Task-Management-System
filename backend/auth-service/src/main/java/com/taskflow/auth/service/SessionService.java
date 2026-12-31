package com.taskflow.auth.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.taskflow.auth.dto.AuthDtos.SessionResponse;
import com.taskflow.auth.entity.RefreshToken.RevokedReason;
import com.taskflow.auth.entity.SignIn;
import com.taskflow.auth.entity.User;
import com.taskflow.auth.repository.RefreshTokenRepository;
import com.taskflow.auth.repository.RefreshTokenRepository.OpenSession;
import com.taskflow.auth.repository.UserRepository;
import com.taskflow.common.audit.AuditAction;
import com.taskflow.common.audit.AuditTrail;
import com.taskflow.common.audit.AuditTrail.Subject;
import com.taskflow.common.error.Exceptions.NotFoundException;

/** The places where somebody is signed in. The user and the present session always come from the access token. */
@Service
public class SessionService {

	private final RefreshTokenRepository tokens;
	private final RefreshTokenService refreshTokens;
	private final SignInHistory history;
	private final UserRepository users;
	private final AuditTrail audit;
	private final Clock clock;

	public SessionService(RefreshTokenRepository tokens, RefreshTokenService refreshTokens, SignInHistory history,
			UserRepository users, AuditTrail audit, Clock clock) {
		this.tokens = tokens;
		this.refreshTokens = refreshTokens;
		this.history = history;
		this.users = users;
		this.audit = audit;
		this.clock = clock;
	}

	/** The present session first, then those used last. */
	@Transactional(readOnly = true)
	public List<SessionResponse> list(long userId, String currentSession) {
		List<OpenSession> open = tokens.findOpenSessions(userId, Instant.now(clock));
		Map<String, SignIn> signIns = history.bySession(open.stream().map(OpenSession::getId).toList());
		return open.stream().map(session -> toResponse(session, signIns.get(session.getId()), currentSession))
				.sorted(Comparator.comparing(SessionResponse::current).reversed()
						.thenComparing(SessionResponse::lastActiveAt, Comparator.reverseOrder()))
				.toList();
	}

	/** @param signIn null for a session from before there was a sign-in history */
	private static SessionResponse toResponse(OpenSession session, SignIn signIn, String currentSession) {
		return new SessionResponse(session.getId(), signIn == null ? null : Devices.describe(signIn.getUserAgent()),
				signIn == null ? null : signIn.getIpAddress(), signIn == null ? null : signIn.getOccurredAt(),
				session.getLastActiveAt(), session.getId().equals(currentSession));
	}

	@Transactional
	public void end(long userId, String sessionId) {
		if (tokens.findOpenSessions(userId, Instant.now(clock)).stream().noneMatch(s -> s.getId().equals(sessionId))) {
			throw new NotFoundException("This session has ended already.");
		}
		endAndRecord(userId, List.of(sessionId));
	}

	/** @param currentSession stays; null = the caller's token does not say, so all of them end */
	@Transactional
	public void endOthers(long userId, String currentSession) {
		endAndRecord(userId, tokens.findOpenSessions(userId, Instant.now(clock)).stream().map(OpenSession::getId)
				.filter(id -> !id.equals(currentSession)).toList());
	}

	private void endAndRecord(long userId, List<String> sessionIds) {
		if (sessionIds.isEmpty()) {
			return;
		}
		Map<String, SignIn> signIns = history.bySession(sessionIds);
		refreshTokens.revokeSessions(sessionIds, RevokedReason.ENDED_BY_USER);
		Subject subject = Subject.user(userId, users.findById(userId).map(User::getFullName).orElse(null));
		for (String id : sessionIds) {
			SignIn signIn = signIns.get(id);
			audit.record(AuditAction.SESSION_ENDED, userId, subject, null,
					signIn == null ? null : Devices.describe(signIn.getUserAgent()));
		}
	}
}
