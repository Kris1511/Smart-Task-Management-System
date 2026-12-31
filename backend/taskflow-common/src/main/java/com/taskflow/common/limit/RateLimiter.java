package com.taskflow.common.limit;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.script.RedisScript;

import com.taskflow.common.redis.RedisAccess;

/**
 * Counts how often somebody does something within a period that starts with the first time. The counts are in Redis, so all
 * instances share them. Without Redis each instance counts for itself: the limit is then higher with several instances, but
 * never gone, and nobody is locked out.
 */
public class RateLimiter {

	private static final Logger log = LoggerFactory.getLogger(RateLimiter.class);

	/** Limits the memory one flood of different callers can take while Redis is down. */
	static final int MAX_LOCAL_COUNTERS = 50_000;

	/** One step, so that a counter can never stay without an end. */
	@SuppressWarnings("rawtypes")
	private static final RedisScript<List> COUNT = RedisScript.of("""
			local count = redis.call('INCR', KEYS[1])
			if count == 1 then redis.call('PEXPIRE', KEYS[1], ARGV[1]) end
			return { count, redis.call('PTTL', KEYS[1]) }
			""", List.class);

	private final RedisAccess redis;
	private final Clock clock;
	private final Map<String, Counter> local = new ConcurrentHashMap<>();

	private record Counter(long count, long endsAtMillis) {
	}

	public RateLimiter(RedisAccess redis, Clock clock) {
		this.redis = redis;
		this.clock = clock;
	}

	/**
	 * Counts one more use.
	 *
	 * @param key what is limited and for whom, e.g. "sign-in:203.0.113.7"
	 * @return 0 if it is allowed, otherwise the seconds until it is again
	 */
	public long use(String key, int limit, Duration period) {
		List<?> shared = redis.ask(r -> r.execute(COUNT, List.of("limit:" + key), Long.toString(period.toMillis())));
		long count;
		long millisLeft;
		if (shared != null) {
			count = ((Number) shared.get(0)).longValue();
			millisLeft = ((Number) shared.get(1)).longValue();
		} else {
			Counter counter = countLocally(key, period);
			count = counter.count();
			millisLeft = counter.endsAtMillis() - clock.millis();
		}
		if (count == limit + 1L) {
			log.warn("Limit reached: {}, more than {} in {} s", key, limit, period.toSeconds()); // once per period, not per refusal
		}
		return count <= limit ? 0 : Math.max(1, (millisLeft + 999) / 1000);
	}

	private Counter countLocally(String key, Duration period) {
		long now = clock.millis();
		if (local.size() >= MAX_LOCAL_COUNTERS) {
			local.values().removeIf(counter -> counter.endsAtMillis() <= now);
			if (local.size() >= MAX_LOCAL_COUNTERS) {
				local.clear(); // last resort: the limits start again rather than the memory growing
			}
		}
		return local.compute(key, (k, before) -> before == null || before.endsAtMillis() <= now
				? new Counter(1, now + period.toMillis())
				: new Counter(before.count() + 1, before.endsAtMillis()));
	}

	/** For the tests. */
	int localCounters() {
		return local.size();
	}
}
