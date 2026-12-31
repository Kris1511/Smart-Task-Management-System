package com.taskflow.auth.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.taskflow.auth.dto.AuthDtos.SignInResponse;
import com.taskflow.auth.entity.RefreshToken.RevokedReason;
import com.taskflow.auth.entity.SignIn;
import com.taskflow.auth.entity.SignIn.Result;
import com.taskflow.auth.repository.SignInRepository;
import com.taskflow.common.web.PageQuery;
import com.taskflow.common.web.PageResponse;

/**
 * Who tried to sign in to an account, when, from where and with what result. Attempts with an address that belongs to no
 * account are only in the audit log, without the address.
 */
@Service
@Transactional(propagation = Propagation.MANDATORY)
public class SignInHistory {

	private final SignInRepository signIns;
	private final Clock clock;

	public SignInHistory(SignInRepository signIns, Clock clock) {
		this.signIns = signIns;
		this.clock = clock;
	}

	/** An attempt that did not lead to a session. Returns its ID. */
	public long attempt(long userId, Result result, ClientInfo client) {
		return add(userId, result, null, client);
	}

	public void signedIn(long userId, String sessionId, ClientInfo client) {
		add(userId, Result.SIGNED_IN, sessionId, client);
	}

	/** The attempt that waited for a code led to a session. */
	public void completed(Long signInId, long userId, String sessionId, ClientInfo client) {
		SignIn waiting = find(signInId);
		if (waiting == null) {
			signedIn(userId, sessionId, client);
		} else {
			waiting.completed(Instant.now(clock), sessionId);
		}
	}

	public void wrongCode(Long signInId) {
		SignIn waiting = find(signInId);
		if (waiting != null) {
			waiting.wrongCode();
		}
	}

	/** The person goes on in a new session in the same browser; that is no new sign-in. */
	public void continueAs(long userId, String current, String next, ClientInfo client) {
		if (current == null || signIns.continueAs(userId, current, next) == 0) {
			signedIn(userId, next, client);
		}
	}

	public void ended(Collection<String> sessionIds, RevokedReason reason) {
		signIns.end(sessionIds, Instant.now(clock), reason);
	}

	@Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
	public Map<String, SignIn> bySession(Collection<String> sessionIds) {
		return signIns.findBySessionIdIn(sessionIds).stream().collect(Collectors.toMap(SignIn::getSessionId, Function.identity()));
	}

	/** Newest first. @param currentSession the session of the person who asks, to mark it; may be null */
	@Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
	public PageResponse<SignInResponse> of(long userId, String currentSession, int page, int size) {
		Sort newestFirst = Sort.by(Sort.Direction.DESC, "occurredAt").and(Sort.by(Sort.Direction.DESC, "id"));
		return PageResponse.from(signIns.findByUserId(userId, PageQuery.of(page, size, null, Set.of(), newestFirst)),
				s -> new SignInResponse(s.getId(), s.getOccurredAt(), s.getResult(), s.getIpAddress(), Devices.describe(s.getUserAgent()),
						s.getEndedAt(), s.getEndReason(), currentSession != null && currentSession.equals(s.getSessionId())));
	}

	private long add(long userId, Result result, String sessionId, ClientInfo client) {
		return signIns.save(new SignIn(userId, Instant.now(clock), result, sessionId, client.ipAddress(), client.userAgent())).getId();
	}

	private SignIn find(Long id) {
		return id == null ? null : signIns.findById(id).orElse(null);
	}
}
