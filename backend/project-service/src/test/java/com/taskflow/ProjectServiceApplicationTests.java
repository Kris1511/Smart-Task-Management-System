package com.taskflow;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import com.taskflow.testsupport.ServiceBaselineTests;

/** The checks every service must pass, plus the project service's own migrations. */
class ProjectServiceApplicationTests extends ServiceBaselineTests {

	@Test
	void flywayMigrationsAreApplied() {
		assertThat(appliedMigrations()).containsExactly("3", "14", "16");
	}
}
