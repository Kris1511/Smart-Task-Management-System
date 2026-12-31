package com.taskflow;

import static org.assertj.core.api.Assertions.assertThat;

import org.springframework.jdbc.core.JdbcTemplate;

import com.taskflow.testsupport.MigrationsKeepDataTests;

/** Tries the notification service's migrations on a database that is in use. */
class NotificationMigrationTest extends MigrationsKeepDataTests {

	/** Whoever had switched a type off must not get it, nor its emails, because of an update. */
	@Override
	protected void checkResult(JdbcTemplate db) {
		assertThat(db.queryForList("SELECT CONCAT(user_id, ' ', type) FROM notification_mutes WHERE in_app_off AND NOT email_off ORDER BY user_id, type",
				String.class)).containsExactly("1 TASK_COMMENTED", "1 TASK_PRIORITY_CHANGED", "1 TASK_UPDATED", "2 TASK_DUE_SOON",
						"2 TASK_MENTIONED", "2 TASK_OVERDUE", "2 TASK_STATUS_CHANGED");
	}
}
