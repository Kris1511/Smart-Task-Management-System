package com.taskflow.task.entity;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

import com.taskflow.common.persistence.AuditedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * Time one person spent on one task. Without an end the timer is running; the database allows one such entry per person.
 * The table also has {@code duration_seconds}, which MySQL calculates and the reports add up.
 */
@Entity
@Table(name = "task_time_entries")
public class TaskTimeEntry extends AuditedEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "task_id", nullable = false, updatable = false)
	private long taskId;

	@Column(name = "user_id", nullable = false, updatable = false)
	private long userId;

	@Column(name = "started_at", nullable = false)
	private Instant startedAt;

	@Column(name = "ended_at")
	private Instant endedAt;

	@Column(name = "duration_seconds", insertable = false, updatable = false)
	private Long durationSeconds;

	@Column(name = "manual", nullable = false)
	private boolean manual;

	@Column(name = "note", length = 255)
	private String note;

	@Version
	@Column(name = "version", nullable = false)
	private long version;

	protected TaskTimeEntry() {
		// for JPA
	}

	/** A timer that starts now. */
	public TaskTimeEntry(long taskId, long userId, Instant startedAt) {
		this.taskId = taskId;
		this.userId = userId;
		this.startedAt = Objects.requireNonNull(startedAt);
	}

	public void stop(Instant at) {
		endedAt = at.isBefore(startedAt) ? startedAt : at; // the clock of the computer may have been set back
	}

	/** Entered or corrected by hand. */
	public void set(Instant startedAt, Instant endedAt, String note) {
		this.startedAt = Objects.requireNonNull(startedAt);
		this.endedAt = Objects.requireNonNull(endedAt);
		this.note = note;
		this.manual = true;
	}

	public boolean isRunning() {
		return endedAt == null;
	}

	/** Null while the timer is running. */
	public Long seconds() {
		return endedAt == null ? null : Duration.between(startedAt, endedAt).toSeconds();
	}

	public Long getId() {
		return id;
	}

	public long getTaskId() {
		return taskId;
	}

	public long getUserId() {
		return userId;
	}

	public Instant getStartedAt() {
		return startedAt;
	}

	public Instant getEndedAt() {
		return endedAt;
	}

	public boolean isManual() {
		return manual;
	}

	public String getNote() {
		return note;
	}
}
