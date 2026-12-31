package com.taskflow.task.api;

import java.time.Duration;
import java.time.Instant;

/** A finished task. {@code dueAt} and the assignee can be null. */
public record TaskCompletion(long projectId, Long assigneeUserId, Instant createdAt, Instant dueAt, Instant completedAt) {

	private static final double SECONDS_PER_DAY = 86_400d;

	/** From creation to completion. */
	public double days() {
		return days(createdAt, completedAt);
	}

	public static double days(Instant createdAt, Instant completedAt) {
		return Duration.between(createdAt, completedAt).toSeconds() / SECONDS_PER_DAY;
	}
}
