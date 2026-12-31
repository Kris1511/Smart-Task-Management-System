package com.taskflow.common.audit;

/** What the audit log records. The names are stored, so they must not change. */
public enum AuditAction {

	SIGNED_IN,
	/** The person is known only if the email address belongs to an account. What was typed is never recorded. */
	SIGN_IN_FAILED,
	SIGNED_OUT,
	/** An old session token was used again, which can mean that it was stolen. The session was ended. */
	SESSION_REUSED,
	/** Somebody ended one of their sessions from another device. */
	SESSION_ENDED,
	PASSWORD_CHANGED,
	/** A link to choose a new password was sent. */
	PASSWORD_RESET_REQUESTED,
	/** A new password was chosen with such a link. */
	PASSWORD_RESET_BY_EMAIL,
	TWO_FACTOR_ENABLED,
	TWO_FACTOR_DISABLED,

	/** New value: the role. */
	USER_CREATED,
	USER_UPDATED,
	USER_ROLE_CHANGED,
	USER_ACTIVATED,
	USER_DEACTIVATED,
	/** An administrator set a new password. */
	USER_PASSWORD_RESET,

	PROJECT_CREATED,
	/** Values: the fields that changed. */
	PROJECT_UPDATED,
	PROJECT_ARCHIVED,
	PROJECT_RESTORED,
	/** Values of the three: the project role. */
	MEMBER_ADDED,
	MEMBER_ROLE_CHANGED,
	MEMBER_REMOVED,

	TASK_CREATED,
	TASK_UPDATED,
	TASK_STATUS_CHANGED,
	TASK_PRIORITY_CHANGED,
	/** Values: user IDs. */
	TASK_ASSIGNEE_CHANGED,
	TASK_DUE_DATE_CHANGED,
	/** Values: minutes. */
	TASK_ESTIMATE_CHANGED,
	TASK_DEPENDENCY_ADDED,
	TASK_DEPENDENCY_REMOVED,
	/** A manager finished the task although it waited for others, named in the new value. */
	TASK_DEPENDENCY_OVERRIDDEN,
	/** New value: the ID of the comment's author. */
	TASK_COMMENT_DELETED,
	TASK_DELETED,

	/** Values of the three: the file names. */
	FILE_ADDED,
	FILE_REPLACED,
	FILE_DELETED;

	/** Whether the old and new value are user IDs, to be shown as names. */
	public boolean valuesAreUsers() {
		return this == TASK_ASSIGNEE_CHANGED || this == TASK_COMMENT_DELETED;
	}
}
