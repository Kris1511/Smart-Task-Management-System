package com.taskflow.task.entity;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;

import com.taskflow.common.persistence.AuditedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * A task in exactly one project, with at most one assignee (MVP). Project and user IDs are logical
 * references to other modules. {@code completedAt} is set exactly while the status is DONE.
 */
@Entity
@Table(name = "tasks")
public class Task extends AuditedEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "project_id", nullable = false, updatable = false)
	private long projectId;

	@Column(name = "title", nullable = false, length = 200)
	private String title;

	@Column(name = "description", length = 5000)
	private String description;

	@Column(name = "assignee_user_id")
	private Long assigneeUserId;

	@Column(name = "reporter_user_id", nullable = false, updatable = false)
	private long reporterUserId;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 20)
	private TaskStatus status;

	@Column(name = "status_rank", nullable = false)
	private int statusRank;

	@Enumerated(EnumType.STRING)
	@Column(name = "priority", nullable = false, length = 20)
	private TaskPriority priority;

	@Column(name = "priority_rank", nullable = false)
	private int priorityRank;

	@Column(name = "due_at")
	private Instant dueAt;

	@Column(name = "estimated_minutes")
	private Integer estimatedMinutes;

	/** For a task created by a recurring rule: the rule and the date it was created for. */
	@Column(name = "recurring_task_id", updatable = false)
	private Long recurringTaskId;

	@Column(name = "occurrence_date", updatable = false)
	private LocalDate occurrenceDate;

	@Column(name = "completed_at")
	private Instant completedAt;

	@Column(name = "deleted_at")
	private Instant deletedAt;

	@Version
	@Column(name = "version", nullable = false)
	private long version;

	protected Task() {
		// for JPA
	}

	public Task(long projectId, String title, long reporterUserId, TaskStatus status, TaskPriority priority,
			Instant now) {
		this.projectId = projectId;
		this.title = Objects.requireNonNull(title);
		this.reporterUserId = reporterUserId;
		setStatus(status, now);
		setPriority(priority);
	}

	/** The task a recurring rule creates for {@code date}. */
	public static Task occurrence(RecurringTask rule, LocalDate date, Instant now) {
		Task task = new Task(rule.getProjectId(), rule.getTitle(), rule.getCreatedByUserId(), TaskStatus.TODO,
				rule.getPriority(), now);
		task.description = rule.getDescription();
		task.estimatedMinutes = rule.getEstimatedMinutes();
		task.recurringTaskId = rule.getId();
		task.occurrenceDate = date;
		return task;
	}

	public boolean isDeleted() {
		return deletedAt != null;
	}

	public void delete(Instant at) {
		if (deletedAt == null) {
			deletedAt = at;
		}
	}

	/** Overdue: has a due time in the past and is not done. */
	public boolean isOverdue(Instant now) {
		return dueAt != null && status != TaskStatus.DONE && dueAt.isBefore(now);
	}

	public Long getId() {
		return id;
	}

	public long getProjectId() {
		return projectId;
	}

	public String getTitle() {
		return title;
	}

	public void setTitle(String title) {
		this.title = Objects.requireNonNull(title);
	}

	public String getDescription() {
		return description;
	}

	public void setDescription(String description) {
		this.description = description;
	}

	public Long getAssigneeUserId() {
		return assigneeUserId;
	}

	public void setAssigneeUserId(Long assigneeUserId) {
		this.assigneeUserId = assigneeUserId;
	}

	public long getReporterUserId() {
		return reporterUserId;
	}

	public TaskStatus getStatus() {
		return status;
	}

	/** Moving to DONE records the completion time; leaving DONE clears it. */
	public void setStatus(TaskStatus status, Instant now) {
		Objects.requireNonNull(status);
		if (status == TaskStatus.DONE && this.status != TaskStatus.DONE) {
			completedAt = now;
		} else if (status != TaskStatus.DONE) {
			completedAt = null;
		}
		this.status = status;
		this.statusRank = status.rank();
	}

	public TaskPriority getPriority() {
		return priority;
	}

	public void setPriority(TaskPriority priority) {
		this.priority = Objects.requireNonNull(priority);
		this.priorityRank = priority.rank();
	}

	public Instant getDueAt() {
		return dueAt;
	}

	public void setDueAt(Instant dueAt) {
		this.dueAt = dueAt;
	}

	public Integer getEstimatedMinutes() {
		return estimatedMinutes;
	}

	public void setEstimatedMinutes(Integer estimatedMinutes) {
		this.estimatedMinutes = estimatedMinutes;
	}

	public Long getRecurringTaskId() {
		return recurringTaskId;
	}

	public LocalDate getOccurrenceDate() {
		return occurrenceDate;
	}

	public long getVersion() {
		return version;
	}

	public Instant getCompletedAt() {
		return completedAt;
	}

	public Instant getDeletedAt() {
		return deletedAt;
	}
}
