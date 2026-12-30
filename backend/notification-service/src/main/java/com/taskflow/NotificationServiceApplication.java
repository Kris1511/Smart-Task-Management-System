package com.taskflow;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * TaskFlow notification service: in-app notifications, preferences and due-soon reminders. Lives in
 * {@code com.taskflow} so component scanning also finds the shared configuration in {@code com.taskflow.common}.
 */
@SpringBootApplication
public class NotificationServiceApplication {

	public static void main(String[] args) {
		SpringApplication.run(NotificationServiceApplication.class, args);
	}
}
