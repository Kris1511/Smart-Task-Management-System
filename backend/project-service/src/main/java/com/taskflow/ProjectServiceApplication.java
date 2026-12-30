package com.taskflow;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * TaskFlow project service: projects, members and project access rules. Lives in {@code com.taskflow} so component
 * scanning also finds the shared configuration in {@code com.taskflow.common}.
 */
@SpringBootApplication
public class ProjectServiceApplication {

	public static void main(String[] args) {
		SpringApplication.run(ProjectServiceApplication.class, args);
	}
}
