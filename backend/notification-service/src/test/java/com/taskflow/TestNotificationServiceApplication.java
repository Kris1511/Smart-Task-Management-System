package com.taskflow;

import org.springframework.boot.SpringApplication;

import com.taskflow.testsupport.TestcontainersConfiguration;

/**
 * Runs the notification service locally against a throwaway Testcontainers MySQL (no .env needed), from backend/:
 * ./mvnw -pl notification-service -am spring-boot:test-run
 */
public class TestNotificationServiceApplication {

	public static void main(String[] args) {
		SpringApplication.from(NotificationServiceApplication::main).with(TestcontainersConfiguration.class).run(args);
	}
}
