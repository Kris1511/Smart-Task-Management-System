package com.taskflow.common.audit;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.springframework.context.ApplicationEventPublisher;

/**
 * Records what somebody did. Call it in the transaction of the change: the record then exists exactly if the change does. It
 * reaches the audit log in the notification service through {@link com.taskflow.common.events.OutgoingEvents}.
 */
public class AuditTrail {

	private final ApplicationEventPublisher publisher;
	private final Clock clock;

	/** What the record is about; see {@link AuditEvent}. */
	public record Subject(AuditSubject type, Long id, String name, Long projectId, Long affectedUserId) {

		/** Somebody nobody knows: a sign-in with an address that belongs to no account. */
		public static final Subject UNKNOWN_USER = new Subject(AuditSubject.USER, null, null, null, null);

		public static Subject user(long id, String fullName) {
			return new Subject(AuditSubject.USER, id, fullName, null, null);
		}

		public static Subject project(long id, String name) {
			return new Subject(AuditSubject.PROJECT, id, name, id, null);
		}

		public static Subject member(long projectId, String projectName, long userId) {
			return new Subject(AuditSubject.PROJECT, projectId, projectName, projectId, userId);
		}

		public static Subject task(long id, String title, long projectId) {
			return new Subject(AuditSubject.TASK, id, title, projectId, null);
		}
	}

	public AuditTrail(ApplicationEventPublisher publisher, Clock clock) {
		this.publisher = publisher;
		this.clock = clock;
	}

	public void record(AuditAction action, Long actorUserId, Subject subject) {
		record(action, actorUserId, subject, null, null);
	}

	public void record(AuditAction action, Long actorUserId, Subject subject, String oldValue, String newValue) {
		publisher.publishEvent(new AuditEvent(action, Instant.now(clock).truncatedTo(ChronoUnit.MICROS), actorUserId,
				subject.type(), subject.id(), subject.name(), subject.projectId(), subject.affectedUserId(), oldValue, newValue));
	}
}
