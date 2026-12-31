package com.taskflow.common.redis;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * The way to ask Redis something. TaskFlow works without Redis, so every caller has an answer of its own for the case that
 * Redis does not give one. The loss of the connection is logged when it starts and when it ends, not every time.
 */
public class RedisAccess {

	private static final Logger log = LoggerFactory.getLogger(RedisAccess.class);

	/**
	 * After a connection could not be made, nobody tries again for so long. An attempt can take half a second, and all callers
	 * wait for the same one.
	 */
	private static final long PAUSE_NANOS = Duration.ofSeconds(1).toNanos();

	private final StringRedisTemplate redis;
	private final AtomicBoolean unavailable = new AtomicBoolean();
	/** By {@link System#nanoTime()}; null = no pause. */
	private final AtomicReference<Long> pauseEnds = new AtomicReference<>();

	public RedisAccess(StringRedisTemplate redis) {
		this.redis = redis;
	}

	/**
	 * The answer, or null if Redis could not be asked. Catches everything on purpose: no fault in here may fail a request,
	 * least of all one whose change is already committed.
	 */
	public <R> R ask(Function<StringRedisTemplate, R> question) {
		Long pause = pauseEnds.get();
		// When it is over, one caller tries and the others do without until the result is known.
		if (pause != null && (System.nanoTime() - pause < 0 || !pauseEnds.compareAndSet(pause, System.nanoTime() + PAUSE_NANOS))) {
			return null;
		}
		try {
			R answer = question.apply(redis);
			pauseEnds.set(null);
			if (unavailable.compareAndSet(true, false)) {
				log.info("Redis is available again");
			}
			return answer;
		} catch (RuntimeException ex) {
			if (ex instanceof RedisConnectionFailureException) {
				pauseEnds.set(System.nanoTime() + PAUSE_NANOS);
			}
			if (unavailable.compareAndSet(false, true)) {
				log.warn("Redis is not available, working without it: {}",
						NestedExceptionUtils.getMostSpecificCause(ex).toString());
			}
			return null;
		}
	}
}
