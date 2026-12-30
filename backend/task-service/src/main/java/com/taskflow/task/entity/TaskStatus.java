package com.taskflow.task.entity;

/** Task workflow states (SRS §2). Declaration order is the sort order of the workflow. */
public enum TaskStatus {
	TODO, IN_PROGRESS, IN_REVIEW, DONE, BLOCKED;

	int rank() {
		return ordinal() + 1;
	}

	/**
	 * The workflow rules, for everybody: a blocked task is unblocked before it is done, and a finished one is reopened
	 * before it is blocked. Every other step is allowed, also back.
	 */
	public boolean canBecome(TaskStatus next) {
		return !(this == BLOCKED && next == DONE) && !(this == DONE && next == BLOCKED);
	}
}
