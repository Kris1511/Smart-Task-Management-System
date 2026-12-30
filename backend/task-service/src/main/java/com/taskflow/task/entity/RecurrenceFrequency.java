package com.taskflow.task.entity;

import java.time.temporal.ChronoUnit;

/** The unit a recurring task repeats in; the rule's interval says every how many of them. */
public enum RecurrenceFrequency {
	DAILY(ChronoUnit.DAYS), WEEKLY(ChronoUnit.WEEKS), MONTHLY(ChronoUnit.MONTHS);

	private final ChronoUnit unit;

	RecurrenceFrequency(ChronoUnit unit) {
		this.unit = unit;
	}

	ChronoUnit unit() {
		return unit;
	}
}
