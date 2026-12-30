package com.taskflow.project.entity;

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

/** A project. {@code ownerUserId} refers to an auth user by ID only. */
@Entity
@Table(name = "projects")
public class Project extends AuditedEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "name", nullable = false, length = 120)
	private String name;

	@Column(name = "description", length = 2000)
	private String description;

	@Column(name = "owner_user_id", nullable = false, updatable = false)
	private long ownerUserId;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 20)
	private ProjectStatus status;

	@Column(name = "start_date")
	private LocalDate startDate;

	@Column(name = "end_date")
	private LocalDate endDate;

	/** Archive time; null while the project is live. */
	@Column(name = "deleted_at")
	private Instant deletedAt;

	@Version
	@Column(name = "version", nullable = false)
	private long version;

	protected Project() {
		// for JPA
	}

	public Project(String name, long ownerUserId, ProjectStatus status) {
		this.name = Objects.requireNonNull(name);
		this.ownerUserId = ownerUserId;
		this.status = Objects.requireNonNull(status);
	}

	public boolean isArchived() {
		return deletedAt != null;
	}

	public void archive(Instant at) {
		if (deletedAt == null) {
			deletedAt = at;
		}
	}

	public void restore() {
		deletedAt = null;
	}

	public Long getId() {
		return id;
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = Objects.requireNonNull(name);
	}

	public String getDescription() {
		return description;
	}

	public void setDescription(String description) {
		this.description = description;
	}

	public long getOwnerUserId() {
		return ownerUserId;
	}

	public ProjectStatus getStatus() {
		return status;
	}

	public void setStatus(ProjectStatus status) {
		this.status = Objects.requireNonNull(status);
	}

	public LocalDate getStartDate() {
		return startDate;
	}

	public LocalDate getEndDate() {
		return endDate;
	}

	public void setDates(LocalDate startDate, LocalDate endDate) {
		this.startDate = startDate;
		this.endDate = endDate;
	}

	public Instant getDeletedAt() {
		return deletedAt;
	}

	/** Goes up with every change. */
	public long getVersion() {
		return version;
	}
}
