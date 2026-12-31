package com.taskflow.common.security;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.taskflow.common.redis.RedisAccess;

/**
 * Sessions that have ended while access tokens of them may still be valid. The auth service adds them, every service refuses
 * their tokens. Without Redis such a token works until it expires on its own, after 15 minutes at the latest.
 */
@Component
public class RevokedSessions {

	private static final Logger log = LoggerFactory.getLogger(RevokedSessions.class);

	/** Tokens are accepted for a minute longer than they say, because clocks differ. */
	private static final Duration CLOCK_SKEW = Duration.ofMinutes(1);

	private final RedisAccess redis;

	public RevokedSessions(RedisAccess redis) {
		this.redis = redis;
	}

	/** @param tokenLifetime how long an access token issued just now would be valid */
	public void add(Collection<String> sessionIds, Duration tokenLifetime) {
		for (String id : sessionIds) {
			Boolean done = redis.ask(r -> {
				r.opsForValue().set(key(id), "1", tokenLifetime.plus(CLOCK_SKEW));
				return true;
			});
			if (done == null) {
				log.warn("Without Redis, access tokens of an ended session stay valid for up to {} s", tokenLifetime.toSeconds());
				return;
			}
		}
	}

	public boolean contains(String sessionId) {
		return Boolean.TRUE.equals(redis.ask(r -> r.hasKey(key(sessionId))));
	}

	/** Those of the sessions that have ended. */
	public Set<String> among(Set<String> sessionIds) {
		if (sessionIds.isEmpty()) {
			return Set.of();
		}
		List<String> ids = new ArrayList<>(sessionIds);
		List<String> found = redis.ask(r -> r.opsForValue().multiGet(ids.stream().map(RevokedSessions::key).toList()));
		Set<String> ended = new HashSet<>();
		for (int i = 0; found != null && i < ids.size(); i++) {
			if (found.get(i) != null) {
				ended.add(ids.get(i));
			}
		}
		return ended;
	}

	private static String key(String sessionId) {
		return "ended-session:" + sessionId;
	}
}
