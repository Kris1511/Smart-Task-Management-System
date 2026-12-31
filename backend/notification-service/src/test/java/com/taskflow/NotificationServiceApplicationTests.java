package com.taskflow;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import com.taskflow.testsupport.ServiceBaselineTests;

/** The checks every service must pass, plus the notification service's own migrations. */
class NotificationServiceApplicationTests extends ServiceBaselineTests {

	@Test
	void flywayMigrationsAreApplied() {
		assertThat(appliedMigrations()).containsExactly("5", "7", "11", "18", "20");
	}
}
