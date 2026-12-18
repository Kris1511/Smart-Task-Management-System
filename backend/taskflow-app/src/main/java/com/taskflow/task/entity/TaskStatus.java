package com.taskflow.task.entity;

/** Task workflow states (SRS §2). Declaration order is the sort order of the workflow. */
public enum TaskStatus {
	TODO, IN_PROGRESS, IN_REVIEW, DONE, BLOCKED;

	int rank() {
		return ordinal() + 1;
	}
}
