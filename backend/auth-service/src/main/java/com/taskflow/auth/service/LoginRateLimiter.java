package com.taskflow.auth.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

import com.taskflow.auth.security.AuthSecurityProperties;
import com.taskflow.common.error.Exceptions.TooManyRequestsException;
import com.taskflow.common.redis.RedisAccess;

/**
 * Limits failed sign-ins per email and per client IP within a sliding window (SRS §9). The failures are counted in Redis, for
 * all instances together, and also in the memory of this instance, which decides while Redis is not available. So the limit
 * always works; only with several instances and without Redis does an attacker get more tries.
 */
@Component
public class LoginRateLimiter {

	/** Safety cap so a flood of distinct keys cannot exhaust memory. */
	private static final int MAX_KEYS = 50_000;

	/**
	 * Time of the failure that has to leave the window before the next try, or empty if there may be one now. A sorted set per
	 * key: one entry per failure, sorted by its time.
	 */
	private static final RedisScript<String> BLOCKED_BY = RedisScript.of("""
			redis.call('ZREMRANGEBYSCORE', KEYS[1], '-inf', ARGV[1])
			local count = redis.call('ZCARD', KEYS[1])
			local max = tonumber(ARGV[2])
			if count < max then return '' end
			return redis.call('ZRANGE', KEYS[1], count - max, count - max, 'WITHSCORES')[2]
			""", String.class);

	private static final RedisScript<Long> RECORD = RedisScript.of("""
			for i, key in ipairs(KEYS) do
				redis.call('ZADD', key, ARGV[1], ARGV[2])
				redis.call('PEXPIRE', key, ARGV[3])
			end
			return #KEYS
			""", Long.class);

	private final Map<String, Deque<Instant>> failures = new ConcurrentHashMap<>();
	private final AuthSecurityProperties.LoginRateLimit limits;
	private final RedisAccess redis;
	private final Clock clock;

	public LoginRateLimiter(AuthSecurityProperties properties, RedisAccess redis, Clock clock) {
		this.limits = properties.loginRateLimit();
		this.redis = redis;
		this.clock = clock;
	}

	/** Throws 429 if either the email or the IP has too many recent failures. */
	public void checkAllowed(String email, String ip) {
		Instant now = Instant.now(clock);
		long wait = Math.max(
				secondsUntilAllowed(emailKey(email), limits.maxFailuresPerEmail(), now),
				secondsUntilAllowed(ipKey(ip), limits.maxFailuresPerIp(), now));
		if (wait > 0) {
			throw new TooManyRequestsException("Too many failed sign-in attempts. Please try again later.", wait);
		}
	}

	public void recordFailure(String email, String ip) {
		Instant now = Instant.now(clock);
		if (failures.size() >= MAX_KEYS) {
			purgeExpired(now);
		}
		record(emailKey(email), now);
		record(ipKey(ip), now);
		redis.ask(r -> r.execute(RECORD, List.of(emailKey(email), ipKey(ip)), Long.toString(now.toEpochMilli()),
				UUID.randomUUID().toString(), Long.toString(limits.window().toMillis())));
	}

	/** A successful sign-in clears the email's failures (the IP's are kept). */
	public void recordSuccess(String email) {
		failures.remove(emailKey(email));
		redis.ask(r -> r.delete(emailKey(email)));
	}

	private void record(String key, Instant now) {
		Deque<Instant> deque = failures.computeIfAbsent(key, k -> new ArrayDeque<>());
		synchronized (deque) {
			prune(deque, now);
			deque.addLast(now);
		}
	}

	private long secondsUntilAllowed(String key, int max, Instant now) {
		String blockedBy = redis.ask(r -> r.execute(BLOCKED_BY, List.of(key),
				Long.toString(now.minus(limits.window()).toEpochMilli()), Integer.toString(max)));
		if (blockedBy == null) {
			return secondsUntilAllowedHere(key, max, now);
		}
		return blockedBy.isEmpty() ? 0 : secondsUntilItLeaves(Instant.ofEpochMilli((long) Double.parseDouble(blockedBy)), now);
	}

	/** By the failures this instance has seen. */
	private long secondsUntilAllowedHere(String key, int max, Instant now) {
		Deque<Instant> deque = failures.get(key);
		if (deque == null) {
			return 0;
		}
		synchronized (deque) {
			prune(deque, now);
			if (deque.size() < max) {
				return 0;
			}
			// Allowed again once enough of the oldest failures leave the window.
			return secondsUntilItLeaves(deque.stream().skip(deque.size() - max).findFirst().orElse(now), now);
		}
	}

	private long secondsUntilItLeaves(Instant failure, Instant now) {
		return Duration.between(now, failure.plus(limits.window())).toSeconds() + 1;
	}

	private void prune(Deque<Instant> deque, Instant now) {
		Instant cutoff = now.minus(limits.window());
		while (!deque.isEmpty() && !deque.peekFirst().isAfter(cutoff)) {
			deque.pollFirst();
		}
	}

	private void purgeExpired(Instant now) {
		failures.entrySet().removeIf(entry -> {
			synchronized (entry.getValue()) {
				prune(entry.getValue(), now);
				return entry.getValue().isEmpty();
			}
		});
		if (failures.size() >= MAX_KEYS) {
			failures.clear(); // last resort under attack; limits restart rather than memory growing
		}
	}

	private static String emailKey(String email) {
		return "sign-in-failures:email:" + Secrets.sha256(email); // no email addresses in Redis
	}

	private static String ipKey(String ip) {
		return "sign-in-failures:ip:" + (ip == null ? "unknown" : ip);
	}
}
