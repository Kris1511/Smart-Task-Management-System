package com.taskflow;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import com.taskflow.testsupport.ServiceBaselineTests;

/** The checks every service must pass, plus the task service's own migrations. */
class TaskServiceApplicationTests extends ServiceBaselineTests {

	@Test
	void flywayMigrationsAreApplied() {
		assertThat(appliedMigrations()).containsExactly("4", "8", "9", "10", "12", "13", "17");
	}
}
