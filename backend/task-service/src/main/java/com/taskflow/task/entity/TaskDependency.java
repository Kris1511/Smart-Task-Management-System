package com.taskflow.task.entity;

import java.time.Instant;
import java.util.Objects;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** The successor waits for the predecessor: it cannot be done before the predecessor is (finish-to-start). */
@Entity
@Table(name = "task_dependencies")
public class TaskDependency {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "predecessor_task_id", nullable = false, updatable = false)
	private long predecessorTaskId;

	@Column(name = "successor_task_id", nullable = false, updatable = false)
	private long successorTaskId;

	@Column(name = "created_by_user_id", nullable = false, updatable = false)
	private long createdByUserId;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected TaskDependency() {
		// for JPA
	}

	public TaskDependency(long predecessorTaskId, long successorTaskId, long createdByUserId, Instant createdAt) {
		this.predecessorTaskId = predecessorTaskId;
		this.successorTaskId = successorTaskId;
		this.createdByUserId = createdByUserId;
		this.createdAt = Objects.requireNonNull(createdAt);
	}

	public Long getId() {
		return id;
	}

	public long getPredecessorTaskId() {
		return predecessorTaskId;
	}

	public long getSuccessorTaskId() {
		return successorTaskId;
	}
}
