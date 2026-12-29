package com.taskflow;

import org.springframework.boot.SpringApplication;

import com.taskflow.testsupport.TestcontainersConfiguration;

/**
 * Runs the app locally against a throwaway Testcontainers MySQL (no .env needed).
 * Start from the IDE, or: ./mvnw -pl taskflow-app -am spring-boot:test-run (from backend/)
 */
public class TestTaskflowApplication {

	public static void main(String[] args) {
		SpringApplication.from(TaskflowApplication::main).with(TestcontainersConfiguration.class).run(args);
	}
}
