package com.taskflow.task.entity;

/** Task priorities (SRS §2), lowest first. Declaration order is the sort order. */
public enum TaskPriority {
	LOW, MEDIUM, HIGH, URGENT;

	int rank() {
		return ordinal() + 1;
	}
}
