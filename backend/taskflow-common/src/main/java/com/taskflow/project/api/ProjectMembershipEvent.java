package com.taskflow.project.api;

import jakarta.validation.constraints.NotNull;

/**
 * Somebody's place in a project changed. Sent to the notification service after the change has committed.
 *
 * @param projectRole the role the person has now, MANAGER or MEMBER; null for REMOVED
 */
public record ProjectMembershipEvent(
		@NotNull Kind kind,
		long projectId,
		@NotNull String projectName,
		long userId,
		long actorUserId,
		String projectRole) {

	public enum Kind {
		ADDED, REMOVED, ROLE_CHANGED
	}
}
