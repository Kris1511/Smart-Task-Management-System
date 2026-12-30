package com.taskflow.task.api;

/** Keeps task assignments in line with project membership. Provided by the task service, used by the project service. */
public interface TaskAssignments {

	/**
	 * Unassigns the user's unfinished tasks in the project, before they are removed from it, and records the change in
	 * each task's history. Finished tasks keep their assignee as a record of who did the work. Safe to repeat.
	 *
	 * @param removedByUserId who is removing the member (shown in the history)
	 */
	void unassignOpenTasks(long projectId, long userId, long removedByUserId);
}
