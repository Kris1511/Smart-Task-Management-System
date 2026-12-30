package com.taskflow.task.entity;

/** ENDED is final: the end date has passed or somebody ended the rule. */
public enum RecurringTaskStatus {
	ACTIVE, PAUSED, ENDED
}
