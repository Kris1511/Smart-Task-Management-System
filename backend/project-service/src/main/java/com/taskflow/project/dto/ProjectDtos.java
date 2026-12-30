package com.taskflow.project.dto;

import java.time.Instant;
import java.time.LocalDate;

import com.taskflow.common.security.Role;
import com.taskflow.project.entity.ProjectRole;
import com.taskflow.project.entity.ProjectStatus;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Request/response contracts for the project module. Entities never leave the module. */
public final class ProjectDtos {

	private ProjectDtos() {
	}

	/** {@code status} defaults to ACTIVE. Dates are calendar dates (no time zone). */
	public record CreateProjectRequest(
			@NotBlank @Size(max = 120) String name,
			@Size(max = 2000) String description,
			ProjectStatus status,
			LocalDate startDate,
			LocalDate endDate) {
	}

	/**
	 * Full replacement of the editable fields; a null date or description clears it. {@code version}: the one the caller
	 * read. If the project has changed since, the answer is 409. Without it nothing is compared.
	 */
	public record UpdateProjectRequest(
			@NotBlank @Size(max = 120) String name,
			@Size(max = 2000) String description,
			@NotNull ProjectStatus status,
			LocalDate startDate,
			LocalDate endDate,
			Long version) {
	}

	public record PersonRef(long id, String fullName) {
	}

	/**
	 * A project as seen by the caller. {@code myRole} is null when the caller is not a member (an admin);
	 * {@code canManage} says whether the caller may edit, archive and manage members.
	 */
	public record ProjectResponse(
			long id,
			String name,
			String description,
			ProjectStatus status,
			LocalDate startDate,
			LocalDate endDate,
			PersonRef owner,
			long memberCount,
			ProjectRole myRole,
			boolean canManage,
			boolean archived,
			Instant archivedAt,
			Instant createdAt,
			Instant updatedAt,
			long version) {
	}

	/** {@code projectRole} defaults to MEMBER; OWNER cannot be assigned. */
	public record AddMemberRequest(@NotNull Long userId, ProjectRole projectRole) {
	}

	public record UpdateMemberRequest(@NotNull ProjectRole projectRole) {
	}

	public record MemberResponse(
			long userId,
			String fullName,
			String email,
			String jobTitle,
			Role role,
			boolean active,
			ProjectRole projectRole,
			Instant joinedAt) {
	}
}
