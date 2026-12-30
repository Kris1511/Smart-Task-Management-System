package com.taskflow.task.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lets only one transaction at a time work on something that is spread over several rows. The lock belongs to the current
 * transaction and ends with it, also after a crash. It works across all instances, because it is a row in MySQL.
 *
 * <p>What was read before the lock was granted may be out of date. So the transaction must be READ_COMMITTED and read what
 * it decides on afterwards.
 */
@Component
@Transactional(propagation = Propagation.MANDATORY)
class TaskLocks {

	private final JdbcTemplate jdbc;

	TaskLocks(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	/** Who waits for whom in a project, and finishing a task of it. */
	public void dependencies(long projectId) {
		lock("dependencies:" + projectId);
	}

	/** The time entries of one person. */
	public void time(long userId) {
		lock("time:" + userId);
	}

	/** Creates the row or, if it is there, locks it: both wait for a transaction that has it. */
	private void lock(String name) {
		jdbc.update("INSERT INTO task_locks (name) VALUES (?) AS new ON DUPLICATE KEY UPDATE name = new.name", name);
	}
}
