package com.taskflow.common.audit;

import java.time.Instant;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import com.taskflow.common.Texts;

/**
 * Something for the audit log. Never contains passwords, tokens or the text of comments.
 *
 * @param actorUserId    who did it; null if unknown (a failed sign-in) or if the system did it
 * @param subjectId      the user, project or task; null for a failed sign-in with an unknown address
 * @param subjectName    its name at that time, because it can change or disappear
 * @param projectId      the project a task belongs to
 * @param affectedUserId for memberships: whose
 */
public record AuditEvent(
		@NotNull AuditAction action,
		@NotNull Instant occurredAt,
		Long actorUserId,
		@NotNull AuditSubject subjectType,
		Long subjectId,
		@Size(max = MAX_NAME) String subjectName,
		Long projectId,
		Long affectedUserId,
		@Size(max = MAX_VALUE) String oldValue,
		@Size(max = MAX_VALUE) String newValue) {

	public static final int MAX_NAME = 200;
	public static final int MAX_VALUE = 500;

	public AuditEvent {
		subjectName = Texts.shorten(subjectName, MAX_NAME);
		oldValue = Texts.shorten(oldValue, MAX_VALUE);
		newValue = Texts.shorten(newValue, MAX_VALUE);
	}
}
