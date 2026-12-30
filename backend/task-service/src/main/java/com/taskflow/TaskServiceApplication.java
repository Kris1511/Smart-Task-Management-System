package com.taskflow;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * TaskFlow task service: tasks, comments and history ({@code task}), and the dashboard, team, analytics and report
 * figures built from them ({@code dashboard}). Lives in {@code com.taskflow} so component scanning also finds the
 * shared configuration in {@code com.taskflow.common}.
 *
 * <p>{@code dashboard} owns no tables and reads tasks only through {@code task.api}. Users come from the auth service,
 * projects and access checks from the project service, and task events go to the notification service, all over HTTP.
 */
@SpringBootApplication
public class TaskServiceApplication {

	public static void main(String[] args) {
		SpringApplication.run(TaskServiceApplication.class, args);
	}
}
