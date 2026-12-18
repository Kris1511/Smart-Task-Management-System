package com.taskflow.task.api;

import java.time.Instant;

/** An assigned, unfinished task with a due time. */
public record DueTask(long taskId, long projectId, String title, long assigneeUserId, Instant dueAt) {
}
