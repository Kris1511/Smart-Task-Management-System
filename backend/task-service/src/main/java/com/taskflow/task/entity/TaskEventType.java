package com.taskflow.task.entity;

/** Kinds of task history entries. */
public enum TaskEventType {
	CREATED, DETAILS_CHANGED, STATUS_CHANGED, PRIORITY_CHANGED, ASSIGNEE_CHANGED, DUE_DATE_CHANGED, DELETED,
	/** Values: minutes. */
	ESTIMATE_CHANGED,
	/** The task now waits for the task named in the new value. */
	DEPENDENCY_ADDED,
	/** The task no longer waits for the task named in the old value. */
	DEPENDENCY_REMOVED,
	/** Finished by a manager although it still waited for the tasks named in the new value. */
	DEPENDENCY_OVERRIDDEN,
	/** The new value is the comment's author, not its text. */
	COMMENT_DELETED,
	/** Values: file names. */
	ATTACHMENT_ADDED, ATTACHMENT_REPLACED, ATTACHMENT_DELETED
}
