package com.taskflow.common.jobs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.MDC;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.data.redis.core.StringRedisTemplate;

import com.taskflow.common.error.Exceptions.ServiceUnavailableException;
import com.taskflow.common.jobs.Jobs.JobStatus;
import com.taskflow.common.redis.RedisAccess;
import com.taskflow.common.redis.TestRedis;
import com.taskflow.common.web.CorrelationIdFilter;

/** Background jobs with their lock in a real Redis. Two {@link Jobs} stand for two instances of a service. */
@ExtendWith(OutputCaptureExtension.class)
class JobsTest {

	private static final StringRedisTemplate REDIS = TestRedis.connect();
	private static final StringRedisTemplate OTHER_CONNECTION = TestRedis.connect();
	private static final Duration A_MINUTE = Duration.ofMinutes(1);

	private final String job = "job-" + UUID.randomUUID();
	private final String lockKey = "lock:task-service:" + job;
	private final Jobs first = instance(REDIS, "task-service");
	private final Jobs second = instance(OTHER_CONNECTION, "task-service");

	private static Jobs instance(StringRedisTemplate redis, String service) {
		return new Jobs(new JobLock(new RedisAccess(redis), service), Clock.systemUTC());
	}

	private static JobStatus status(Jobs jobs) {
		assertThat(jobs.statuses()).hasSize(1);
		return jobs.statuses().get(0);
	}

	// ---- One instance at a time ----

	@Test
	void aJobRunsInOneInstanceAtATime() {
		AtomicInteger runs = new AtomicInteger();
		boolean ran = first.run(job, A_MINUTE, () -> {
			assertThat(second.run(job, A_MINUTE, runs::incrementAndGet)).as("while the first is at it").isFalse();
			return runs.incrementAndGet();
		});
		assertThat(ran).isTrue();
		assertThat(runs).hasValue(1);
		assertThat(REDIS.hasKey(lockKey)).as("released at once").isFalse();

		assertThat(second.run(job, A_MINUTE, runs::incrementAndGet)).isTrue();
		assertThat(runs).hasValue(2);
	}

	@Test
	void ofManyInstancesThatStartAtTheSameTimeOneDoesTheJob() throws Exception {
		int instances = 8;
		AtomicInteger runs = new AtomicInteger();
		CountDownLatch start = new CountDownLatch(1);
		CountDownLatch othersGaveUp = new CountDownLatch(instances - 1);
		ExecutorService threads = Executors.newFixedThreadPool(instances);
		try {
			List<Future<Boolean>> results = new ArrayList<>();
			for (int i = 0; i < instances; i++) {
				Jobs jobs = instance(i % 2 == 0 ? REDIS : OTHER_CONNECTION, "task-service");
				results.add(threads.submit(() -> {
					start.await();
					boolean ran = jobs.run(job, A_MINUTE, () -> {
						try {
							othersGaveUp.await(20, TimeUnit.SECONDS);
						} catch (InterruptedException e) {
							Thread.currentThread().interrupt();
						}
						return runs.incrementAndGet();
					});
					if (!ran) {
						othersGaveUp.countDown();
					}
					return ran;
				}));
			}
			start.countDown();
			int ran = 0;
			for (Future<Boolean> result : results) {
				ran += result.get(30, TimeUnit.SECONDS) ? 1 : 0;
			}
			assertThat(ran).isEqualTo(1);
			assertThat(runs).hasValue(1);
		} finally {
			threads.shutdownNow();
		}
	}

	@Test
	void theLockEndsByItselfWhenItsOwnerDies() {
		first.run(job, A_MINUTE, () -> {
			assertThat(REDIS.getExpire(lockKey, TimeUnit.SECONDS)).isBetween(1L, 60L);
			assertThat(REDIS.opsForValue().get(lockKey)).as("a random owner").hasSize(36);
			return 0;
		});
		// An instance that died left its lock behind.
		new JobLock(new RedisAccess(REDIS), "task-service").acquire(job, JobLock.newOwner(), Duration.ofMillis(300));
		assertThat(second.run(job, A_MINUTE, () -> 1)).isFalse();
		await().atMost(Duration.ofSeconds(10)).until(() -> second.run(job, A_MINUTE, () -> 1));
	}

	@Test
	void aJobThatOutlivedItsLockDoesNotTakeAwayTheLockOfTheNextOne(CapturedOutput output) {
		first.run(job, A_MINUTE, () -> {
			REDIS.opsForValue().set(lockKey, "the next owner", A_MINUTE); // as if the first lock had expired
			return 1;
		});
		assertThat(REDIS.opsForValue().get(lockKey)).isEqualTo("the next owner");
		assertThat(output).contains("Job " + job + " took longer than 60 s");
		assertThat(status(first).failingSince()).as("the work itself was done").isNull();
	}

	@Test
	void jobsWithTheSameNameInDifferentServicesDoNotDisturbEachOther() {
		Jobs otherService = instance(REDIS, "project-service");
		assertThat(first.run(job, A_MINUTE, () -> otherService.run(job, A_MINUTE, () -> 1) ? 1 : 0)).isTrue();
		assertThat(status(first).lastHandled()).isEqualTo(1);
	}

	@Test
	void withoutRedisTheJobRunsAnyway() {
		Jobs alone = new Jobs(new JobLock(TestRedis.unavailable(), "task-service"), Clock.systemUTC());
		assertThat(alone.run(job, A_MINUTE, () -> 3)).isTrue();
		assertThat(status(alone).lastHandled()).isEqualTo(3);
	}

	// ---- What is remembered and logged ----

	@Test
	void aFailureIsLoggedRememberedAndLeftToTheNextRun(CapturedOutput output) {
		Instant before = Instant.now();
		assertThat(first.run(job, A_MINUTE, () -> {
			throw new IllegalStateException("no luck");
		})).as("it ran").isTrue();
		assertThat(output).contains("Job " + job + " failed").contains("no luck");
		assertThat(REDIS.hasKey(lockKey)).as("released after a failure too").isFalse();
		Instant since = status(first).failingSince();
		assertThat(since).isBetween(before, Instant.now());

		first.run(job, A_MINUTE, () -> {
			throw new ServiceUnavailableException();
		});
		assertThat(status(first).failingSince()).as("since the first failure").isEqualTo(since);
		assertThat(status(first).lastRunAt()).isAfterOrEqualTo(since);
		assertThat(output).contains("another service is unavailable");

		first.run(job, A_MINUTE, () -> 5);
		assertThat(status(first)).satisfies(ok -> {
			assertThat(ok.name()).isEqualTo(job);
			assertThat(ok.failingSince()).isNull();
			assertThat(ok.lastHandled()).isEqualTo(5);
			assertThat(ok.lastMillis()).isNotNegative();
		});
	}

	@Test
	void everyRunHasAnIdOfItsOwnForTheLogs() {
		List<String> ids = new ArrayList<>();
		for (int i = 0; i < 2; i++) {
			first.run(job, A_MINUTE, () -> {
				ids.add(MDC.get(CorrelationIdFilter.MDC_KEY));
				return 0;
			});
		}
		assertThat(ids).doesNotHaveDuplicates().allSatisfy(id -> assertThat(id).matches("job-[0-9a-f-]{36}"));
		assertThat(MDC.get(CorrelationIdFilter.MDC_KEY)).isNull();

		MDC.put(CorrelationIdFilter.MDC_KEY, "request-1");
		try {
			first.run(job, A_MINUTE, () -> 0);
			assertThat(MDC.get(CorrelationIdFilter.MDC_KEY)).isEqualTo("request-1");
		} finally {
			MDC.remove(CorrelationIdFilter.MDC_KEY);
		}
	}
}
