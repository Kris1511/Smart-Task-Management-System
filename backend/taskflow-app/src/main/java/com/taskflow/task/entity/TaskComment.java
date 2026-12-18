package com.taskflow.task.entity;

import java.time.Instant;
import java.util.Objects;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "task_comments")
public class TaskComment {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "task_id", nullable = false, updatable = false)
	private long taskId;

	@Column(name = "author_user_id", nullable = false, updatable = false)
	private long authorUserId;

	@Column(name = "body", nullable = false, updatable = false, length = 2000)
	private String body;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected TaskComment() {
		// for JPA
	}

	public TaskComment(long taskId, long authorUserId, String body, Instant createdAt) {
		this.taskId = taskId;
		this.authorUserId = authorUserId;
		this.body = Objects.requireNonNull(body);
		this.createdAt = Objects.requireNonNull(createdAt);
	}

	public Long getId() {
		return id;
	}

	public long getTaskId() {
		return taskId;
	}

	public long getAuthorUserId() {
		return authorUserId;
	}

	public String getBody() {
		return body;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}
}
