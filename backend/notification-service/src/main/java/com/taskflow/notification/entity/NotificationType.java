package com.taskflow.notification.entity;

public enum NotificationType {
	TASK_ASSIGNED(false, true),
	TASK_UNASSIGNED(false, false),
	TASK_STATUS_CHANGED(true, false),
	TASK_PRIORITY_CHANGED(true, false),
	TASK_UPDATED(true, false),
	TASK_COMMENTED(true, false),
	TASK_MENTIONED(true, false),
	TASK_DUE_SOON(true, true),
	TASK_OVERDUE(true, true),
	PROJECT_MEMBER_ADDED(false, true),
	PROJECT_MEMBER_REMOVED(false, false),
	PROJECT_ROLE_CHANGED(false, false);

	private final boolean optional;
	private final boolean emailed;

	NotificationType(boolean optional, boolean emailed) {
		this.optional = optional;
		this.emailed = emailed;
	}

	/** Whether users may switch this type off. What somebody was given or lost is always delivered. */
	public boolean isOptional() {
		return optional;
	}

	/** Whether it is also sent by email, if the user has not switched that off. */
	public boolean isEmailed() {
		return emailed;
	}
}
