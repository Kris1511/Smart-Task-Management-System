package com.taskflow.testsupport;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.utility.DockerImageName;

/** Real MySQL for tests — same pinned image as infrastructure/docker-compose.yml. Requires Docker. */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

	public static final String MYSQL_IMAGE = "mysql:8.4.13";

	@Bean
	@ServiceConnection
	MySQLContainer mysqlContainer() {
		return new MySQLContainer(DockerImageName.parse(MYSQL_IMAGE));
	}
}
