package com.taskflow.task.api;

/** Estimated and actual time of a task. {@code seconds}: all finished time ever, by everybody. */
public record TaskEffort(long taskId, String title, Integer estimatedMinutes, long seconds) {
}
