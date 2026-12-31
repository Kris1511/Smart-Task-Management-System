package com.taskflow.common.limit;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.data.redis.core.StringRedisTemplate;

import com.taskflow.common.redis.RedisAccess;
import com.taskflow.common.redis.TestRedis;

/** The counters in a real Redis, and in memory when there is none. */
@ExtendWith(OutputCaptureExtension.class)
class RateLimiterTest {

	private static final StringRedisTemplate REDIS = TestRedis.connect();
	private static final Duration A_MINUTE = Duration.ofMinutes(1);

	private final String key = "test:" + UUID.randomUUID();

	private static RateLimiter shared() {
		return new RateLimiter(new RedisAccess(REDIS), Clock.systemUTC());
	}

	@Test
	void instancesCountTogether() {
		RateLimiter first = shared();
		RateLimiter second = new RateLimiter(new RedisAccess(TestRedis.connect()), Clock.systemUTC());

		assertThat(first.use(key, 3, A_MINUTE)).isZero();
		assertThat(second.use(key, 3, A_MINUTE)).isZero();
		assertThat(first.use(key, 3, A_MINUTE)).isZero();
		assertThat(first.use(key, 3, A_MINUTE)).isBetween(1L, 60L);
		assertThat(second.use(key, 3, A_MINUTE)).isBetween(1L, 60L);
		assertThat(second.use(key + "-else", 3, A_MINUTE)).as("somebody else").isZero();
		assertThat(REDIS.getExpire("limit:" + key, TimeUnit.SECONDS)).as("the counter goes by itself").isBetween(1L, 60L);
	}

	@Test
	void afterThePeriodItStartsAgain() throws InterruptedException {
		RateLimiter limiter = shared();
		Duration period = Duration.ofSeconds(1);
		assertThat(limiter.use(key, 1, period)).isZero();
		long wait = limiter.use(key, 1, period);
		if (wait > 0) { // else the computer was so slow that the second is already over
			assertThat(wait).isEqualTo(1);
			Thread.sleep(wait * 1000 + 50);
			assertThat(limiter.use(key, 1, period)).as("after the time it named").isZero();
		}
	}

	@Test
	void exactlyTheAllowedNumberPassesWhenAllComeAtOnce() {
		RateLimiter limiter = shared();
		List<Long> waits = IntStream.range(0, 60).parallel().mapToObj(i -> limiter.use(key, 25, A_MINUTE)).toList();
		assertThat(waits.stream().filter(wait -> wait == 0)).hasSize(25);
	}

	@Test
	void reachingTheLimitIsLoggedOnceAndNotForEveryRefusal(CapturedOutput output) {
		RateLimiter limiter = shared();
		IntStream.range(0, 6).forEach(i -> limiter.use(key, 2, A_MINUTE));
		assertThat(output.toString().split("Limit reached: " + key, -1)).hasSize(2);
	}

	// ---- Without Redis ----

	@Test
	void withoutRedisEachInstanceCountsForItself() {
		MovableClock clock = new MovableClock();
		RateLimiter first = new RateLimiter(TestRedis.unavailable(), clock);
		RateLimiter second = new RateLimiter(TestRedis.unavailable(), clock);

		assertThat(first.use(key, 2, A_MINUTE)).isZero();
		clock.now = clock.now.plusSeconds(20);
		assertThat(first.use(key, 2, A_MINUTE)).isZero();
		assertThat(first.use(key, 2, A_MINUTE)).as("the period began with the first use").isEqualTo(40);
		assertThat(second.use(key, 2, A_MINUTE)).isZero();

		clock.now = clock.now.plusSeconds(40);
		assertThat(first.use(key, 2, A_MINUTE)).isZero();
	}

	@Test
	void aFloodOfDifferentCallersDoesNotFillTheMemory() {
		MovableClock clock = new MovableClock();
		RateLimiter limiter = new RateLimiter(new RedisAccess(null), clock); // null: fails at once, without a connection attempt
		IntStream.range(0, RateLimiter.MAX_LOCAL_COUNTERS - 1).forEach(i -> limiter.use("old" + i, 1, A_MINUTE));
		clock.now = clock.now.plusSeconds(61);
		limiter.use(key, 1, A_MINUTE);
		assertThat(limiter.localCounters()).isEqualTo(RateLimiter.MAX_LOCAL_COUNTERS);

		limiter.use("new", 1, A_MINUTE);
		assertThat(limiter.localCounters()).as("ended periods are forgotten").isEqualTo(2);
		assertThat(limiter.use(key, 1, A_MINUTE)).as("a running one is not").isPositive();

		IntStream.range(0, 2 * RateLimiter.MAX_LOCAL_COUNTERS).forEach(i -> limiter.use("flood" + i, 1, A_MINUTE));
		assertThat(limiter.localCounters()).isLessThanOrEqualTo(RateLimiter.MAX_LOCAL_COUNTERS);
	}

	private static final class MovableClock extends Clock {

		private Instant now = Instant.parse("2026-12-31T10:00:00Z");

		@Override
		public Instant instant() {
			return now;
		}

		@Override
		public ZoneId getZone() {
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(ZoneId zone) {
			return this;
		}
	}
}
