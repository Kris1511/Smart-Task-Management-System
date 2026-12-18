package com.taskflow.task.entity;

/** Kinds of task history entries. */
public enum TaskEventType {
	CREATED, DETAILS_CHANGED, STATUS_CHANGED, PRIORITY_CHANGED, ASSIGNEE_CHANGED, DUE_DATE_CHANGED, DELETED
}
