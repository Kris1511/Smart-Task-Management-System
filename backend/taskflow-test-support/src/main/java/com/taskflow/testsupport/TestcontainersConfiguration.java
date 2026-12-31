package com.taskflow.testsupport;

import java.util.UUID;

import javax.sql.DataSource;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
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

	/** A new, empty database of its own on the same server, for tests of the migrations themselves. */
	static DataSource newDatabase() {
		MYSQL.start();
		String name = "extra_" + UUID.randomUUID().toString().replace("-", "");
		// Testcontainers gives root the same password as the normal user.
		new JdbcTemplate(new DriverManagerDataSource(MYSQL.getJdbcUrl(), "root", MYSQL.getPassword())).execute("CREATE DATABASE " + name);
		return new DriverManagerDataSource(MYSQL.getJdbcUrl().replace("/" + MYSQL.getDatabaseName(), "/" + name), "root", MYSQL.getPassword());
	}

	@Bean
	@ServiceConnection
	MySQLContainer mysqlContainer() {
		return MYSQL; // started by the first context; starting it again does nothing
	}
}
