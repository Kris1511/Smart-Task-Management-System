package com.taskflow.notification.entity;

public enum NotificationType {
	TASK_ASSIGNED(false), TASK_UNASSIGNED(false), TASK_STATUS_CHANGED(true), TASK_PRIORITY_CHANGED(true), TASK_UPDATED(true),
	TASK_COMMENTED(true), TASK_MENTIONED(true), TASK_DUE_SOON(true), TASK_OVERDUE(true),
	PROJECT_MEMBER_ADDED(false), PROJECT_MEMBER_REMOVED(false), PROJECT_ROLE_CHANGED(false);

	private final boolean optional;

	NotificationType(boolean optional) {
		this.optional = optional;
	}

	/** Whether users may switch this type off. What somebody was given or lost is always delivered. */
	public boolean isOptional() {
		return optional;
	}
}
