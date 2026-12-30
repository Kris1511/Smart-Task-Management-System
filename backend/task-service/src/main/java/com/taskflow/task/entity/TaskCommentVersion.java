package com.taskflow.task.entity;

import java.time.Instant;
import java.util.Objects;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A text that a comment had once. Never changed. */
@Entity
@Table(name = "task_comment_versions")
public class TaskCommentVersion {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "comment_id", nullable = false, updatable = false)
	private long commentId;

	@Column(name = "body", nullable = false, updatable = false, length = 2000)
	private String body;

	@Column(name = "written_at", nullable = false, updatable = false)
	private Instant writtenAt;

	@Column(name = "replaced_at", nullable = false, updatable = false)
	private Instant replacedAt;

	protected TaskCommentVersion() {
		// for JPA
	}

	TaskCommentVersion(long commentId, String body, Instant writtenAt, Instant replacedAt) {
		this.commentId = commentId;
		this.body = Objects.requireNonNull(body);
		this.writtenAt = Objects.requireNonNull(writtenAt);
		this.replacedAt = Objects.requireNonNull(replacedAt);
	}

	public String getBody() {
		return body;
	}

	public Instant getWrittenAt() {
		return writtenAt;
	}
}
