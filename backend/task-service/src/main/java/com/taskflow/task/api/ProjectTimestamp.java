package com.taskflow.task.api;

import java.time.Instant;

/** When something happened to a task of a project (e.g. created or completed). */
public record ProjectTimestamp(long projectId, Instant at) {
}
