package com.taskflow;

import org.springframework.boot.SpringApplication;

import com.taskflow.testsupport.RedisTestConfiguration;
import com.taskflow.testsupport.TestcontainersConfiguration;

/**
 * Runs the project service locally against a throwaway MySQL and Redis in containers (no .env needed), from backend/:
 * ./mvnw -pl project-service -am spring-boot:test-run
 */
public class TestProjectServiceApplication {

	public static void main(String[] args) {
		SpringApplication.from(ProjectServiceApplication::main)
				.with(TestcontainersConfiguration.class, RedisTestConfiguration.class).run(args);
	}
}
