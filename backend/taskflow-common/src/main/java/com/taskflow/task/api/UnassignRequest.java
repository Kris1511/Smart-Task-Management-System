package com.taskflow.task.api;

import jakarta.validation.constraints.Positive;

/** Body of {@code POST /internal/tasks/unassign}. */
public record UnassignRequest(@Positive long projectId, @Positive long userId, @Positive long removedByUserId) {
}
