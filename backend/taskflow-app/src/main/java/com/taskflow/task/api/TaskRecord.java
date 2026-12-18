package com.taskflow.task.api;

import java.time.Instant;

/** A task's fields for exports. Status and priority are enum names; people are user IDs. */
public record TaskRecord(long id, long projectId, String title, String status, String priority, Long assigneeUserId,
		long reporterUserId, Instant createdAt, Instant dueAt, Instant completedAt) {
}
