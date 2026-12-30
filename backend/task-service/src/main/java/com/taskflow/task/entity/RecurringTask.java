package com.taskflow.task.entity;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Objects;
import java.util.Optional;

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

/** A rule that creates the same task again and again in one project. What it creates are ordinary tasks. */
@Entity
@Table(name = "recurring_tasks")
public class RecurringTask extends AuditedEntity {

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

	@Enumerated(EnumType.STRING)
	@Column(name = "priority", nullable = false, length = 20)
	private TaskPriority priority;

	@Column(name = "estimated_minutes")
	private Integer estimatedMinutes;

	@Enumerated(EnumType.STRING)
	@Column(name = "frequency", nullable = false, length = 10)
	private RecurrenceFrequency frequency;

	@Column(name = "interval_count", nullable = false)
	private int interval;

	@Column(name = "start_date", nullable = false)
	private LocalDate startDate;

	@Column(name = "end_date")
	private LocalDate endDate;

	@Column(name = "time_zone", nullable = false, length = 64)
	private String timeZone;

	@Column(name = "create_days_before", nullable = false)
	private int createDaysBefore;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 10)
	private RecurringTaskStatus status = RecurringTaskStatus.PAUSED;

	@Column(name = "next_date")
	private LocalDate nextDate;

	@Column(name = "next_run_at")
	private Instant nextRunAt;

	@Column(name = "created_by_user_id", nullable = false, updatable = false)
	private long createdByUserId;

	@Version
	@Column(name = "version", nullable = false)
	private long version;

	protected RecurringTask() {
		// for JPA
	}

	public RecurringTask(long projectId, long createdByUserId) {
		this.projectId = projectId;
		this.createdByUserId = createdByUserId;
	}

	/** What the created tasks look like. */
	public void setContent(String title, String description, Long assigneeUserId, TaskPriority priority,
			Integer estimatedMinutes) {
		this.title = Objects.requireNonNull(title);
		this.description = description;
		this.assigneeUserId = assigneeUserId;
		this.priority = Objects.requireNonNull(priority);
		this.estimatedMinutes = estimatedMinutes;
	}

	/** When they are created. Call {@link #continueFrom} afterwards if the rule is active. */
	public void setSchedule(Recurrence recurrence, ZoneId zone, int createDaysBefore) {
		this.frequency = recurrence.frequency();
		this.interval = recurrence.interval();
		this.startDate = recurrence.start();
		this.endDate = recurrence.end();
		this.timeZone = zone.getId();
		this.createDaysBefore = createDaysBefore;
	}

	/** Active, with the first date on or after {@code day} as the next one; ended if there is none. */
	public void continueFrom(LocalDate day) {
		Optional<LocalDate> next = recurrence().onOrAfter(day);
		status = next.isPresent() ? RecurringTaskStatus.ACTIVE : RecurringTaskStatus.ENDED;
		nextDate = next.orElse(null);
		nextRunAt = next.map(date -> date.minusDays(createDaysBefore).atStartOfDay(zone()).toInstant()).orElse(null);
	}

	public void pause() {
		stop(RecurringTaskStatus.PAUSED);
	}

	public void end() {
		stop(RecurringTaskStatus.ENDED);
	}

	private void stop(RecurringTaskStatus status) {
		this.status = status;
		nextDate = null;
		nextRunAt = null;
	}

	public Recurrence recurrence() {
		return new Recurrence(frequency, interval, startDate, endDate);
	}

	public ZoneId zone() {
		return ZoneId.of(timeZone);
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

	public String getDescription() {
		return description;
	}

	public Long getAssigneeUserId() {
		return assigneeUserId;
	}

	public TaskPriority getPriority() {
		return priority;
	}

	public Integer getEstimatedMinutes() {
		return estimatedMinutes;
	}

	public int getCreateDaysBefore() {
		return createDaysBefore;
	}

	public RecurringTaskStatus getStatus() {
		return status;
	}

	public LocalDate getNextDate() {
		return nextDate;
	}

	public Instant getNextRunAt() {
		return nextRunAt;
	}

	public long getCreatedByUserId() {
		return createdByUserId;
	}

	public long getVersion() {
		return version;
	}
}
