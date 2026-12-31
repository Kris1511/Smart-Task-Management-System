package com.taskflow.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Set;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

import com.taskflow.common.error.Exceptions.TooManyRequestsException;
import com.taskflow.common.redis.RedisAccess;
import com.taskflow.testsupport.RedisTestConfiguration;

/** The same rules with a real Redis, and what only Redis makes possible: instances that count together. */
class LoginRateLimiterWithRedisTest extends LoginRateLimiterTest {

	private static final GenericContainer<?> REDIS = new GenericContainer<>(DockerImageName.parse(RedisTestConfiguration.REDIS_IMAGE))
			.withExposedPorts(6379);

	private static LettuceConnectionFactory connection;
	private static StringRedisTemplate redis;

	@BeforeAll
	static void start() {
		REDIS.start();
		connection = new LettuceConnectionFactory(new RedisStandaloneConfiguration(REDIS.getHost(), REDIS.getFirstMappedPort()));
		connection.afterPropertiesSet();
		connection.start();
		redis = new StringRedisTemplate(connection);
	}

	@AfterAll
	static void stop() {
		connection.destroy();
		REDIS.stop();
	}

	@BeforeEach
	void forgetEarlierTests() {
		redis.delete(redis.keys("*"));
	}

	@Override
	protected RedisAccess redis() {
		return new RedisAccess(redis);
	}

	@Test
	void instancesCountTogether() {
		LoginRateLimiter other = newLimiter();
		fail("a@x.test", "10.0.0.1", 2);
		assertThatCode(() -> other.checkAllowed("a@x.test", "10.0.0.2")).doesNotThrowAnyException();
		other.recordFailure("a@x.test", "10.0.0.2");
		assertThatThrownBy(() -> other.checkAllowed("a@x.test", "10.0.0.3")).isInstanceOf(TooManyRequestsException.class);
		assertThatThrownBy(() -> newLimiter().checkAllowed("a@x.test", "10.0.0.3")).as("also one that has just started")
				.isInstanceOf(TooManyRequestsException.class);

		other.recordSuccess("a@x.test");
		assertThatCode(() -> newLimiter().checkAllowed("a@x.test", "10.0.0.3")).doesNotThrowAnyException();
	}

	@Test
	void redisHoldsNoAddressesOfPeopleAndForgetsByItself() {
		fail("anna@x.test", "10.0.0.1", 1);
		Set<String> keys = redis.keys("*");
		assertThat(keys).hasSize(2).noneMatch(key -> key.contains("anna"));
		assertThat(keys).allSatisfy(key -> assertThat(redis.getExpire(key, TimeUnit.SECONDS)).isBetween(1L, 15 * 60L));
	}
}
