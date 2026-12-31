package com.taskflow.audit;

import java.time.Instant;

import org.hibernate.annotations.Immutable;

import com.taskflow.common.audit.AuditAction;
import com.taskflow.common.audit.AuditSubject;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** An entry of the audit log, for reading only; {@link AuditLogService} adds them. The fields: {@code AuditEvent}. */
@Entity
@Immutable
@Table(name = "audit_logs")
public class AuditRecord {

	@Id
	private Long id;

	@Enumerated(EnumType.STRING)
	@Column(name = "action", nullable = false, length = 40)
	private AuditAction action;

	@Column(name = "occurred_at", nullable = false)
	private Instant occurredAt;

	@Column(name = "actor_user_id")
	private Long actorUserId;

	@Enumerated(EnumType.STRING)
	@Column(name = "subject_type", nullable = false, length = 20)
	private AuditSubject subjectType;

	@Column(name = "subject_id")
	private Long subjectId;

	@Column(name = "subject_name", length = 200)
	private String subjectName;

	@Column(name = "project_id")
	private Long projectId;

	@Column(name = "affected_user_id")
	private Long affectedUserId;

	@Column(name = "old_value", length = 500)
	private String oldValue;

	@Column(name = "new_value", length = 500)
	private String newValue;

	@Column(name = "request_id", length = 64)
	private String requestId;

	protected AuditRecord() {
		// for JPA
	}

	public Long getId() {
		return id;
	}

	public AuditAction getAction() {
		return action;
	}

	public Instant getOccurredAt() {
		return occurredAt;
	}

	public Long getActorUserId() {
		return actorUserId;
	}

	public AuditSubject getSubjectType() {
		return subjectType;
	}

	public Long getSubjectId() {
		return subjectId;
	}

	public String getSubjectName() {
		return subjectName;
	}

	public Long getProjectId() {
		return projectId;
	}

	public Long getAffectedUserId() {
		return affectedUserId;
	}

	public String getOldValue() {
		return oldValue;
	}

	public String getNewValue() {
		return newValue;
	}

	public String getRequestId() {
		return requestId;
	}
}
