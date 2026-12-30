package com.taskflow.project.entity;

/** Lifecycle of a project. Archiving is separate (soft delete via {@code deleted_at}). */
public enum ProjectStatus {
	PLANNING, ACTIVE, ON_HOLD, COMPLETED
}
