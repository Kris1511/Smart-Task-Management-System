package com.taskflow.common.redis;

import java.time.Duration;

import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

/** A real Redis for the tests of this module, one container for all of them. Every test uses keys of its own. */
public final class TestRedis {

	/** Same image as infrastructure/docker-compose.yml. */
	private static final GenericContainer<?> REDIS = new GenericContainer<>(DockerImageName.parse("redis:8.12.2-alpine"))
			.withExposedPorts(6379);

	static {
		REDIS.start();
	}

	private TestRedis() {
	}

	/** A connection of its own, as every instance of a service has one. */
	public static StringRedisTemplate connect() {
		return connect(REDIS.getFirstMappedPort());
	}

	/** Like a Redis that is down. */
	public static RedisAccess unavailable() {
		return new RedisAccess(connect(1));
	}

	private static StringRedisTemplate connect(int port) {
		LettuceConnectionFactory factory = new LettuceConnectionFactory(
				new RedisStandaloneConfiguration(REDIS.getHost(), port),
				LettuceClientConfiguration.builder().commandTimeout(Duration.ofSeconds(10)).build());
		factory.afterPropertiesSet();
		factory.start();
		return new StringRedisTemplate(factory);
	}
}
