package com.taskflow;

import org.springframework.boot.SpringApplication;

/**
 * Runs the app locally against a throwaway Testcontainers MySQL (no .env needed).
 * Start from the IDE, or: ./mvnw spring-boot:test-run
 */
public class TestTaskflowApplication {

	public static void main(String[] args) {
		SpringApplication.from(TaskflowApplication::main).with(TestcontainersConfiguration.class).run(args);
	}
}
