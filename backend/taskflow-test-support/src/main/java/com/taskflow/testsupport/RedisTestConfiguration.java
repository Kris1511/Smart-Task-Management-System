package com.taskflow.testsupport;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Real Redis for the services that cache something — same pinned image as infrastructure/docker-compose.yml. One
 * container per test JVM, like {@link TestcontainersConfiguration}. Without this import a test has no Redis at all:
 * the test settings of those services point to a closed port.
 */
@TestConfiguration(proxyBeanMethods = false)
public class RedisTestConfiguration {

	public static final String REDIS_IMAGE = "redis:8.12.2-alpine";

	private static final GenericContainer<?> REDIS = new GenericContainer<>(DockerImageName.parse(REDIS_IMAGE))
			.withExposedPorts(6379);

	@Bean
	@ServiceConnection(name = "redis")
	GenericContainer<?> redisContainer() {
		return REDIS;
	}
}
