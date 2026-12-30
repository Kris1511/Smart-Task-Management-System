package com.taskflow;

import org.springframework.boot.SpringApplication;

import com.taskflow.testsupport.RedisTestConfiguration;
import com.taskflow.testsupport.TestcontainersConfiguration;

/**
 * Runs the task service locally against a throwaway MySQL and Redis in containers (no .env needed), from backend/:
 * ./mvnw -pl task-service -am spring-boot:test-run
 */
public class TestTaskServiceApplication {

	public static void main(String[] args) {
		SpringApplication.from(TaskServiceApplication::main)
				.with(TestcontainersConfiguration.class, RedisTestConfiguration.class).run(args);
	}
}
