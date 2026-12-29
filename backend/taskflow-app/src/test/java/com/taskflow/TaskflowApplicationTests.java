package com.taskflow;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import com.taskflow.testsupport.ServiceBaselineTests;

/** The checks every service must pass, plus this application's own migrations. */
class TaskflowApplicationTests extends ServiceBaselineTests {

	@Test
	void flywayMigrationsAreApplied() {
		assertThat(appliedMigrations()).containsExactly("3", "4", "5", "7");
	}
}
