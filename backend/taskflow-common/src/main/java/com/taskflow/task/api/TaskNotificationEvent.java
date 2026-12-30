package com.taskflow.task.api;

import java.util.List;

import jakarta.validation.constraints.NotNull;

/**
 * Something happened to a task that people may need to hear about. Sent to the notification service after the
 * task change has committed; the notification service decides who is told.
 *
 * @param assigneeUserId the assignee after the change (null if unassigned)
 * @param previousAssigneeUserId for ASSIGNED/UNASSIGNED: the assignee before the change
 * @param oldValue for STATUS_CHANGED and PRIORITY_CHANGED: the previous status or priority name
 * @param newValue for STATUS_CHANGED and PRIORITY_CHANGED: the new name; for COMMENTED and MENTIONED: the comment text
 * @param changes for UPDATED: what changed, e.g. "due date", "details"
 * @param mentionedUserIds for COMMENTED and MENTIONED: who is addressed in the comment. The task service has checked that
 * they belong to the project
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
		List<String> changes,
		List<Long> mentionedUserIds) {

	/** An event without mentions. */
	public TaskNotificationEvent(Kind kind, long taskId, String taskTitle, long actorUserId, Long assigneeUserId,
			Long previousAssigneeUserId, long reporterUserId, String oldValue, String newValue, List<String> changes) {
		this(kind, taskId, taskTitle, actorUserId, assigneeUserId, previousAssigneeUserId, reporterUserId, oldValue, newValue,
				changes, List.of());
	}

	public enum Kind {
		ASSIGNED, UNASSIGNED, STATUS_CHANGED, PRIORITY_CHANGED, UPDATED, COMMENTED,
		/** Somebody was added to an existing comment; only they are told. */
		MENTIONED
	}
}
