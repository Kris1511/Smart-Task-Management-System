package com.taskflow.common.cache;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionSynchronizationUtils;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

import com.taskflow.common.config.TimeConfig;
import com.taskflow.common.redis.RedisConfig;

/**
 * {@link ProjectCache} against a real Redis, with the settings the services use (taskflow-cache-defaults.yml). Every test
 * uses projects and keys of its own.
 */
@ExtendWith(OutputCaptureExtension.class)
class ProjectCacheTest {

	/** Same image as infrastructure/docker-compose.yml. */
	private static final GenericContainer<?> REDIS = new GenericContainer<>(DockerImageName.parse("redis:8.12.2-alpine"))
			.withExposedPorts(6379);
	private static final Duration TTL = Duration.ofSeconds(45);
	private static final AtomicLong NEXT = new AtomicLong(1);

	private static ConfigurableApplicationContext context;
	private static ProjectCache cache;
	private static StringRedisTemplate redis;

	private final long project = NEXT.getAndIncrement();
	private final long otherProject = NEXT.getAndIncrement();
	private final String key = "dashboard:user:" + NEXT.getAndIncrement();
	/** Stands for the database: what a value computed now would contain. */
	private final AtomicInteger current = new AtomicInteger(1);
	private final AtomicInteger loads = new AtomicInteger();

	/** Has every kind of value that the cached answers have. */
	record Figures(int version, Instant at, LocalDate day, Double rate, Double unknown, Kind kind, Map<Kind, Long> counts) {
	}

	enum Kind {
		LOW, HIGH
	}

	@Configuration(proxyBeanMethods = false)
	@ImportAutoConfiguration({ DataRedisAutoConfiguration.class, JacksonAutoConfiguration.class })
	@Import({ CacheConfig.class, RedisConfig.class, TimeConfig.class })
	static class OnlyTheCache {
	}

	private static ConfigurableApplicationContext open(String host, int port, String... more) {
		List<String> settings = new ArrayList<>(List.of("--spring.config.location=classpath:taskflow-redis-defaults.yml,classpath:taskflow-cache-defaults.yml",
				"--spring.data.redis.host=" + host, "--spring.data.redis.port=" + port));
		settings.addAll(List.of(more));
		return new SpringApplicationBuilder(OnlyTheCache.class).web(WebApplicationType.NONE).run(settings.toArray(String[]::new));
	}

	@BeforeAll
	static void start() {
		REDIS.start();
		context = open(REDIS.getHost(), REDIS.getFirstMappedPort(), "--spring.data.redis.timeout=10s",
				"--spring.data.redis.connect-timeout=10s"); // no false misses on a slow machine; the limits have their own test
		cache = context.getBean(ProjectCache.class);
		redis = context.getBean(StringRedisTemplate.class);
	}

	@AfterAll
	static void stop() {
		context.close();
		REDIS.stop();
	}

	private Figures compute() {
		loads.incrementAndGet();
		return new Figures(current.get(), Instant.parse("2026-12-29T10:15:30.123456Z"), LocalDate.of(2026, 12, 29), 0.4375, null,
				Kind.HIGH, Map.of(Kind.LOW, 3L));
	}

	private Figures get(ProjectCache cache, String scope) {
		return cache.get(key, TTL, scope, List.of(otherProject, project), Figures.class, this::compute);
	}

	private Figures get() {
		return get(cache, "UTC");
	}

	private String projectKey(long id) {
		return "project:" + id + ":task-summary";
	}

	/** One value per project; {@code asked} collects which ones had to be computed. */
	private Map<Long, Figures> getEach(ProjectCache cache, List<Long> ids, List<Long> asked) {
		Function<Collection<Long>, Map<Long, Figures>> load = missing -> {
			asked.addAll(missing);
			return missing.stream().collect(Collectors.toMap(Function.identity(), id -> compute()));
		};
		return cache.getEach(this::projectKey, TTL, ids, Figures.class, load);
	}

	// ---- Hit and miss ----

	@Test
	void theSecondReadIsAnsweredFromRedisWithTheSameValue() {
		Figures first = get();
		Figures second = get();

		assertThat(loads).hasValue(1);
		assertThat(second).isEqualTo(first);
		assertThat(redis.getExpire(key, TimeUnit.SECONDS)).isBetween(1L, TTL.toSeconds());
	}

	@Test
	void anotherScopeOrAnotherSetOfProjectsIsAMiss() {
		get();
		get(cache, "Asia/Kolkata");
		assertThat(loads).hasValue(2);

		cache.get(key, TTL, "Asia/Kolkata", List.of(project), Figures.class, this::compute);
		assertThat(loads).as("a project is no longer visible").hasValue(3);
	}

	@Test
	void onlyTheMissingProjectsAreComputed() {
		List<Long> asked = new ArrayList<>();
		getEach(cache, List.of(project), asked);
		asked.clear();

		Map<Long, Figures> both = getEach(cache, List.of(otherProject, project, project), asked);

		assertThat(asked).containsExactly(otherProject);
		assertThat(both).containsOnlyKeys(project, otherProject);
		assertThat(redis.getExpire(projectKey(otherProject), TimeUnit.SECONDS)).isBetween(1L, TTL.toSeconds());
		assertThat(getEach(cache, List.of(), asked)).isEmpty();
	}

	// ---- Changes ----

	@Test
	void aChangeShowsAtOnceInEveryCopyThatContainsTheProjectAndInNoOther() {
		List<Long> asked = new ArrayList<>();
		get();
		getEach(cache, List.of(project, otherProject), asked);
		asked.clear();
		current.set(2);

		cache.projectChanged(project);

		assertThat(get().version()).isEqualTo(2);
		assertThat(getEach(cache, List.of(project, otherProject), asked).get(project).version()).isEqualTo(2);
		assertThat(asked).containsExactly(project);
	}

	@Test
	void aChangeCountsOnlyOnceItIsCommitted() {
		get();
		TransactionSynchronizationManager.initSynchronization();
		try {
			cache.projectChanged(project);
			get();
			assertThat(loads).as("before the commit").hasValue(1);

			TransactionSynchronizationUtils.triggerAfterCommit();
		} finally {
			TransactionSynchronizationManager.clearSynchronization();
		}
		get();
		assertThat(loads).as("after the commit").hasValue(2);
	}

	@Test
	void aRolledBackChangeKeepsTheCopy() {
		get();
		TransactionSynchronizationManager.initSynchronization();
		cache.projectChanged(project);
		TransactionSynchronizationManager.clearSynchronization(); // ends without a commit

		get();
		assertThat(loads).hasValue(1);
	}

	/** The classic gap of a cache: read the old data, then somebody saves, then store what was read. */
	@Test
	void aValueComputedWhileSomebodySavedIsNotUsedAgain() {
		Figures old = cache.get(key, TTL, "UTC", List.of(project, otherProject), Figures.class, () -> {
			Figures beforeTheChange = compute();
			current.set(2);
			cache.projectChanged(project);
			return beforeTheChange;
		});
		assertThat(old.version()).isEqualTo(1);

		assertThat(get().version()).isEqualTo(2);
	}

	/** What nobody reports, such as a new user name, shows when the copy has expired. */
	@Test
	void anUnreportedChangeShowsAfterTheCopyExpires() throws InterruptedException {
		Duration shortTtl = Duration.ofSeconds(2);
		cache.get(key, shortTtl, "UTC", List.of(project), Figures.class, this::compute);
		current.set(2);
		assertThat(cache.get(key, shortTtl, "UTC", List.of(project), Figures.class, this::compute).version()).isEqualTo(1);

		Thread.sleep(shortTtl.toMillis() + 200);

		assertThat(cache.get(key, shortTtl, "UTC", List.of(project), Figures.class, this::compute).version()).isEqualTo(2);
	}

	@Test
	void aMarkOutlivesEveryCopy() {
		cache.projectChanged(project);
		assertThat(redis.getExpire("project:" + project + ":changed", TimeUnit.SECONDS))
				.isGreaterThan(2 * CacheProperties.MAX_TTL.toSeconds());
	}

	// ---- Faults ----

	/** A new connection per question would cost more than many answers save. */
	@Test
	void nothingOpensAConnectionOfItsOwn() {
		get(cache, "today");
		String before = connectionsSoFar();
		for (int i = 0; i < 3; i++) {
			cache.projectChanged(project);
			get(cache, "today"); // miss: read, compute, store
			cache.getEach(id -> "each:" + id, TTL, List.of(project, otherProject), Integer.class,
					ids -> ids.stream().collect(Collectors.toMap(Function.identity(), id -> 1)));
		}
		assertThat(connectionsSoFar()).isEqualTo(before);
	}

	private static String connectionsSoFar() {
		return redis.execute((RedisCallback<String>) connection -> connection.serverCommands().info("stats")
				.getProperty("total_connections_received"));
	}

	@Test
	void anUnreadableCopyIsReplaced() {
		get();
		redis.opsForValue().set(key, "not a copy", TTL);
		assertThat(get().version()).isEqualTo(1);
		get();
		assertThat(loads).hasValue(2);
	}

	@Test
	void withoutRedisEverythingIsComputedAndItIsLoggedOnce(CapturedOutput output) throws IOException {
		int closedPort;
		try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
			closedPort = socket.getLocalPort();
		}
		try (ConfigurableApplicationContext withoutRedis = open("127.0.0.1", closedPort)) {
			ProjectCache cache = withoutRedis.getBean(ProjectCache.class);

			assertThat(get(cache, "UTC").version()).isEqualTo(1);
			current.set(2);
			cache.projectChanged(project);
			assertThat(get(cache, "UTC").version()).isEqualTo(2);
			assertThat(getEach(cache, List.of(project, otherProject), new ArrayList<>())).hasSize(2);
		}
		assertThat(output.getAll().split("Redis is not available", -1)).as("log messages").hasSize(2);
	}

	/** Connected, but no answer: every question ends at its time limit, and the copies are used again afterwards. */
	@Test
	void aRedisThatHangsCostsLittleAndIsUsedAgainWhenItIsBack() {
		String id = REDIS.getContainerId();
		try (ConfigurableApplicationContext normal = open(REDIS.getHost(), REDIS.getFirstMappedPort())) {
			ProjectCache cache = normal.getBean(ProjectCache.class);
			normal.getBean(StringRedisTemplate.class).hasKey(key); // connects

			REDIS.getDockerClient().pauseContainerCmd(id).exec();
			long start = System.nanoTime();
			try {
				assertThat(get(cache, "UTC").version()).isEqualTo(1);
			} finally {
				REDIS.getDockerClient().unpauseContainerCmd(id).exec();
			}
			assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(5));
			assertThat(loads).hasValue(1);

			get();
			get();
			assertThat(loads).as("one miss, then a hit").hasValue(2);
		}
	}

	@Test
	void aMissingProductionSettingStopsTheStart() {
		assertThatThrownBy(() -> open("${REDIS_HOST_THAT_IS_NOT_SET}", 6379)).hasStackTraceContaining("REDIS_HOST_THAT_IS_NOT_SET");
		assertThatThrownBy(() -> open("localhost", 6379, "--spring.data.redis.password=${REDIS_PASSWORD_THAT_IS_NOT_SET}"))
				.hasStackTraceContaining("REDIS_PASSWORD_THAT_IS_NOT_SET");
	}

	@Test
	void lifetimesStayShort() {
		assertThat(context.getBean(CacheProperties.class))
				.isEqualTo(new CacheProperties(Duration.ofSeconds(45), Duration.ofSeconds(45), Duration.ofMinutes(2)));
		assertThatIllegalArgumentException()
				.isThrownBy(() -> new CacheProperties(Duration.ofHours(1), Duration.ofSeconds(45), Duration.ofMinutes(2)))
				.withMessageContaining("dashboard-ttl");
		assertThatIllegalArgumentException()
				.isThrownBy(() -> new CacheProperties(Duration.ofSeconds(45), Duration.ZERO, Duration.ofMinutes(2)))
				.withMessageContaining("task-summary-ttl");
	}
}
