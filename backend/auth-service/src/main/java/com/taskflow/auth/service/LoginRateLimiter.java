package com.taskflow.auth.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

import com.taskflow.auth.security.AuthSecurityProperties;
import com.taskflow.common.error.Exceptions.TooManyRequestsException;

/**
 * Limits failed sign-ins per email and per client IP within a sliding window (SRS §9).
 * In-memory and per instance: good for the single-node MVP; move to Redis when the
 * auth service runs on several nodes (Phase 8/9).
 */
@Component
public class LoginRateLimiter {

	/** Safety cap so a flood of distinct keys cannot exhaust memory. */
	private static final int MAX_KEYS = 50_000;

	private final Map<String, Deque<Instant>> failures = new ConcurrentHashMap<>();
	private final AuthSecurityProperties.LoginRateLimit limits;
	private final Clock clock;

	public LoginRateLimiter(AuthSecurityProperties properties, Clock clock) {
		this.limits = properties.loginRateLimit();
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
	}

	/** A successful sign-in clears the email's failures (the IP's are kept). */
	public void recordSuccess(String email) {
		failures.remove(emailKey(email));
	}

	private void record(String key, Instant now) {
		Deque<Instant> deque = failures.computeIfAbsent(key, k -> new ArrayDeque<>());
		synchronized (deque) {
			prune(deque, now);
			deque.addLast(now);
		}
	}

	private long secondsUntilAllowed(String key, int max, Instant now) {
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
			Instant oldestBlocking = deque.stream().skip(deque.size() - max).findFirst().orElse(now);
			return Duration.between(now, oldestBlocking.plus(limits.window())).toSeconds() + 1;
		}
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
		return "email:" + email;
	}

	private static String ipKey(String ip) {
		return "ip:" + (ip == null ? "unknown" : ip);
	}
}
