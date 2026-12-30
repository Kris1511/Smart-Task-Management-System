package com.taskflow.task.api;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/** Which tasks are due soon, for reminders. Provided by the task service. */
public interface DueTaskQuery {

	/** The longest period one call may ask for. */
	Duration MAX_WINDOW = Duration.ofDays(7);

	/**
	 * Assigned, unfinished tasks due in {@code from ≤ dueAt < to}, soonest first, across all live projects. Tasks in
	 * archived projects are left out: those are read-only, so nobody needs a reminder.
	 */
	List<DueTask> dueBetween(Instant from, Instant to);
}
