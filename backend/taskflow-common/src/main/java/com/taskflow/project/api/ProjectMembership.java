package com.taskflow.project.api;

/** One person's membership of one project. {@code projectRole} is OWNER, MANAGER or MEMBER. */
public record ProjectMembership(long projectId, long userId, String projectRole) {
}
