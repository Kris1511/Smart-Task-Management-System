package com.taskflow.dashboard.dto;

import java.util.List;

import com.taskflow.common.security.Role;
import com.taskflow.dashboard.dto.DashboardDtos.WorkloadStatus;

/** GET /api/team. */
public final class TeamDtos {

	private TeamDtos() {
	}

	/** A project the member belongs to, among the projects the caller can see. */
	public record MemberProject(long id, String name, String projectRole) {
	}

	/** {@code openTasks}/{@code overdueTasks} count only tasks in the projects the caller can see (or the chosen one). */
	public record TeamMember(long userId, String fullName, String email, String jobTitle, Role role, boolean active,
			List<MemberProject> projects, long openTasks, long overdueTasks, WorkloadStatus workload) {
	}
}
