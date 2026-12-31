package com.taskflow.audit;

import java.time.Instant;

import com.taskflow.common.audit.AuditAction;
import com.taskflow.common.audit.AuditSubject;

public final class AuditDtos {

	private AuditDtos() {
	}

	/** {@code name} is null if the account cannot be looked up. */
	public record Person(long id, String name) {
	}

	/**
	 * One entry of the audit log.
	 *
	 * @param actor         who did it; null if unknown (a failed sign-in) or if the system did it
	 * @param subjectId     the user, project or task; null for a sign-in with an address that belongs to no account
	 * @param subjectName   its name at that time
	 * @param projectId     the project it belongs to, if any
	 * @param affectedUser  for memberships: whose
	 * @param oldValue      depends on the action; user IDs are shown as names
	 * @param requestId     connects the entry with the log files
	 */
	public record AuditEntry(long id, Instant occurredAt, AuditAction action, Person actor, AuditSubject subjectType,
			Long subjectId, String subjectName, Long projectId, Person affectedUser, String oldValue, String newValue,
			String requestId) {
	}
}
