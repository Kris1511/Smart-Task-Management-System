package com.taskflow.notification.entity;

public enum NotificationType {
	TASK_ASSIGNED(false), TASK_UNASSIGNED(false), TASK_STATUS_CHANGED(true), TASK_UPDATED(true),
	TASK_COMMENTED(true), TASK_DUE_SOON(true);

	private final boolean optional;

	NotificationType(boolean optional) {
		this.optional = optional;
	}

	/** Whether users may switch this type off. Assignment changes are always delivered. */
	public boolean isOptional() {
		return optional;
	}
}
