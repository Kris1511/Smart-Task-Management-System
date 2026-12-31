package com.taskflow.common.redis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.redis.RedisConnectionFailureException;

/** Redis is asked before every request, so its absence must not cost each of them the time of a failed connection. */
class RedisAccessTest {

	private final AtomicInteger asked = new AtomicInteger();
	private final AtomicBoolean down = new AtomicBoolean(true);
	private final RedisAccess redis = new RedisAccess(null);

	private String ask() {
		return redis.ask(r -> {
			asked.incrementAndGet();
			if (down.get()) {
				throw new RedisConnectionFailureException("nobody there");
			}
			return "answer";
		});
	}

	@Test
	void afterAFailedConnectionNobodyTriesForASecond() {
		for (int i = 0; i < 100; i++) {
			assertThat(ask()).isNull();
		}

		assertThat(asked).hasValue(1);
	}

	@Test
	void itIsUsedAgainSoonAfterItIsBack() {
		assertThat(ask()).isNull();
		down.set(false);

		await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> assertThat(ask()).isEqualTo("answer"));
		assertThat(ask()).isEqualTo("answer");
	}

	/** It is there, only this one answer did not come. */
	@Test
	void anotherErrorCausesNoPause() {
		String failed = redis.ask(r -> {
			throw new QueryTimeoutException("too slow");
		});
		down.set(false);

		assertThat(failed).isNull();
		assertThat(ask()).isEqualTo("answer");
	}
}
