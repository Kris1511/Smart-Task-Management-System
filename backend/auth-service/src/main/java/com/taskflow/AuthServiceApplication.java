package com.taskflow;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * TaskFlow auth service: users, sign-in, tokens, profiles and user administration. Lives in {@code com.taskflow}
 * so component scanning also finds the shared configuration in {@code com.taskflow.common}.
 */
@SpringBootApplication
public class AuthServiceApplication {

	public static void main(String[] args) {
		SpringApplication.run(AuthServiceApplication.class, args);
	}
}
