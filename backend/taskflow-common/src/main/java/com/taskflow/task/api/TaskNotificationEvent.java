package com.taskflow.task.api;

import java.util.List;

import jakarta.validation.constraints.NotNull;

/**
 * Something happened to a task that people may need to hear about. Sent to the notification service after the
 * task change has committed; the notification service decides who is told.
 *
 * @param assigneeUserId the assignee after the change (null if unassigned)
 * @param previousAssigneeUserId for ASSIGNED/UNASSIGNED: the assignee before the change
 * @param oldValue for STATUS_CHANGED: the previous status name
 * @param newValue for STATUS_CHANGED: the new status name; for COMMENTED: the comment text
 * @param changes for UPDATED: what changed, e.g. "priority", "due date", "details"
 */
public record TaskNotificationEvent(
		@NotNull Kind kind,
		long taskId,
		@NotNull String taskTitle,
		long actorUserId,
		Long assigneeUserId,
		Long previousAssigneeUserId,
		long reporterUserId,
		String oldValue,
		String newValue,
		List<String> changes) {

	public enum Kind {
		ASSIGNED, UNASSIGNED, STATUS_CHANGED, UPDATED, COMMENTED
	}
}
