package com.taskflow.project.entity;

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

/** Membership of one user in one project. {@code userId} refers to an auth user by ID only. */
@Entity
@Table(name = "project_members")
public class ProjectMember {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "project_id", nullable = false, updatable = false)
	private long projectId;

	@Column(name = "user_id", nullable = false, updatable = false)
	private long userId;

	@Enumerated(EnumType.STRING)
	@Column(name = "project_role", nullable = false, length = 20)
	private ProjectRole projectRole;

	@Column(name = "joined_at", nullable = false, updatable = false)
	private Instant joinedAt;

	protected ProjectMember() {
		// for JPA
	}

	public ProjectMember(long projectId, long userId, ProjectRole projectRole, Instant joinedAt) {
		this.projectId = projectId;
		this.userId = userId;
		this.projectRole = Objects.requireNonNull(projectRole);
		this.joinedAt = Objects.requireNonNull(joinedAt);
	}

	public Long getId() {
		return id;
	}

	public long getProjectId() {
		return projectId;
	}

	public long getUserId() {
		return userId;
	}

	public ProjectRole getProjectRole() {
		return projectRole;
	}

	public void setProjectRole(ProjectRole projectRole) {
		this.projectRole = Objects.requireNonNull(projectRole);
	}

	public Instant getJoinedAt() {
		return joinedAt;
	}
}
