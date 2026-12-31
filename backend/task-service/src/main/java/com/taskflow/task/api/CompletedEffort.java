package com.taskflow.task.api;

/** A finished task's estimate, null if it has none, and all the time recorded on it. */
public record CompletedEffort(long projectId, Integer estimatedMinutes, long seconds) {
}
