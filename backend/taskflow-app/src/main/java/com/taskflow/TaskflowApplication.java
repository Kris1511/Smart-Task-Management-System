package com.taskflow;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * TaskFlow backend — modular monolith.
 *
 * <p>Top-level packages are modules with strict boundaries ({@code auth}, {@code project},
 * {@code task}, {@code notification}, {@code dashboard}) plus shared {@code common} code.
 * A module never uses another module's entities or repositories; cross-module calls go
 * through small public interfaces so each module can later become its own service (Phase 8).
 */
@SpringBootApplication
public class TaskflowApplication {

	public static void main(String[] args) {
		SpringApplication.run(TaskflowApplication.class, args);
	}
}
