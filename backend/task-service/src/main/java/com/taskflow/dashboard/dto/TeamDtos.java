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

	/**
	 * Everything is counted only in the projects the caller can see (or the chosen one).
	 *
	 * @param openTasks            tasks that are not finished, the overdue ones included
	 * @param completedTasks       finished in the last 30 days
	 * @param estimatedMinutes     the estimates of the open tasks added up
	 * @param tasksWithoutEstimate open tasks that are missing in {@code estimatedMinutes}
	 */
	public record TeamMember(long userId, String fullName, String email, String jobTitle, Role role, boolean active,
			List<MemberProject> projects, long openTasks, long overdueTasks, long completedTasks, long estimatedMinutes,
			long tasksWithoutEstimate, WorkloadStatus workload) {
	}
}
