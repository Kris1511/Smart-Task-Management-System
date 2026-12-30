package com.taskflow.testsupport;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Real MySQL for tests — same pinned image as infrastructure/docker-compose.yml. Requires Docker.
 *
 * <p>One container per test JVM (one per service), shared by every Spring context in it: starting MySQL is the
 * slowest part of the suite. So no test may assume an empty database; each creates and counts its own data.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

	public static final String MYSQL_IMAGE = "mysql:8.4.13";

	private static final MySQLContainer MYSQL = new MySQLContainer(DockerImageName.parse(MYSQL_IMAGE));

	@Bean
	@ServiceConnection
	MySQLContainer mysqlContainer() {
		return MYSQL; // started by the first context; starting it again does nothing
	}
}
