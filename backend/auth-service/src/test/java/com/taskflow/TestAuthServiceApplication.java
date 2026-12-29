package com.taskflow;

import org.springframework.boot.SpringApplication;

import com.taskflow.testsupport.TestcontainersConfiguration;

/**
 * Runs the auth service locally against a throwaway Testcontainers MySQL (no .env needed), from backend/:
 * ./mvnw -pl auth-service -am spring-boot:test-run
 */
public class TestAuthServiceApplication {

	public static void main(String[] args) {
		SpringApplication.from(AuthServiceApplication::main).with(TestcontainersConfiguration.class).run(args);
	}
}
