package com.taskflow.project.api;

/**
 * What other modules may know about a project the caller can see: its name, whether it is archived
 * (read-only) and whether the caller may manage it (ADMIN, or PROJECT_MANAGER with project role
 * OWNER/MANAGER).
 */
public record ProjectRef(long id, String name, boolean archived, boolean canManage) {
}
