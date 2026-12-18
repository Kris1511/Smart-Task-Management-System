package com.taskflow.task.api;

import java.util.List;

/**
 * Published by the task module when something happens that people may need to hear about. Listeners run
 * after the task change has committed; the notification module decides who is told. In Phase 8 this
 * becomes a message or an internal call to the notification service.
 *
 * @param assigneeUserId the assignee after the change (null if unassigned)
 * @param previousAssigneeUserId for ASSIGNED/UNASSIGNED: the assignee before the change
 * @param oldValue for STATUS_CHANGED: the previous status name
 * @param newValue for STATUS_CHANGED: the new status name; for COMMENTED: the comment text
 * @param changes for UPDATED: what changed, e.g. "priority", "due date", "details"
 */
public record TaskNotificationEvent(
		Kind kind,
		long taskId,
		String taskTitle,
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
