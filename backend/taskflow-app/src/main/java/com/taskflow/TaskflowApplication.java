package com.taskflow;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * TaskFlow app — the modules not yet extracted into their own service.
 *
 * <p>Top-level packages are modules with strict boundaries ({@code project}, {@code task},
 * {@code notification}, {@code dashboard}). Users come from the auth service over HTTP; shared code is in taskflow-common.
 * A module never uses another module's entities or repositories; cross-module calls go
 * through small public interfaces so each module can become its own service (Phase 8).
 */
@SpringBootApplication
public class TaskflowApplication {

	public static void main(String[] args) {
		SpringApplication.run(TaskflowApplication.class, args);
	}
}
