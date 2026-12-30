package com.taskflow.task.api;

/** Finished time of one person on one task within a period. */
public record TimeSpent(long projectId, long taskId, long userId, long seconds) {
}
