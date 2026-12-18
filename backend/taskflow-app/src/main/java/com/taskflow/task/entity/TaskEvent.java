package com.taskflow.task.entity;

import java.time.Instant;
import java.util.Objects;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** One history entry: who changed what on a task, from which value to which. Never updated. */
@Entity
@Table(name = "task_history")
public class TaskEvent {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "task_id", nullable = false, updatable = false)
	private long taskId;

	@Column(name = "actor_user_id", nullable = false, updatable = false)
	private long actorUserId;

	@Enumerated(EnumType.STRING)
	@Column(name = "type", nullable = false, updatable = false, length = 30)
	private TaskEventType type;

	@Column(name = "old_value", updatable = false)
	private String oldValue;

	@Column(name = "new_value", updatable = false)
	private String newValue;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected TaskEvent() {
		// for JPA
	}

	public TaskEvent(long taskId, long actorUserId, TaskEventType type, String oldValue, String newValue,
			Instant createdAt) {
		this.taskId = taskId;
		this.actorUserId = actorUserId;
		this.type = Objects.requireNonNull(type);
		this.oldValue = oldValue;
		this.newValue = newValue;
		this.createdAt = Objects.requireNonNull(createdAt);
	}

	public Long getId() {
		return id;
	}

	public long getTaskId() {
		return taskId;
	}

	public long getActorUserId() {
		return actorUserId;
	}

	public TaskEventType getType() {
		return type;
	}

	public String getOldValue() {
		return oldValue;
	}

	public String getNewValue() {
		return newValue;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}
}
