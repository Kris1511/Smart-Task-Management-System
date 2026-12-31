package com.taskflow;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import com.taskflow.testsupport.ServiceBaselineTests;

/** The checks every service must pass, plus the auth service's own migrations. */
class AuthServiceApplicationTests extends ServiceBaselineTests {

	@Test
	void flywayMigrationsAreApplied() {
		assertThat(appliedMigrations()).containsExactly("1", "2", "6", "15", "19");
	}
}
