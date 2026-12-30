package com.taskflow.dashboard.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;

import com.taskflow.auth.api.UserDirectory;
import com.taskflow.auth.api.UserSummary;
import com.taskflow.common.error.Exceptions.BadRequestException;
import com.taskflow.common.error.Exceptions.NotFoundException;
import com.taskflow.common.security.CurrentUser;
import com.taskflow.common.web.PageQuery;
import com.taskflow.common.web.PageResponse;
import com.taskflow.dashboard.dto.TeamDtos.MemberProject;
import com.taskflow.dashboard.dto.TeamDtos.TeamMember;
import com.taskflow.project.api.ProjectDirectory;
import com.taskflow.project.api.ProjectInfo;
import com.taskflow.project.api.ProjectMembership;
import com.taskflow.task.api.TaskStatistics;
import com.taskflow.task.api.TaskStatisticsSnapshot.AssigneeLoad;

/**
 * Team members: everyone who belongs to a project the caller can see (ADMIN: every live project), with
 * their open and overdue tasks in those projects. People in no shared project are not listed, so this
 * reveals nothing beyond what the project member lists already show.
 */
@Service
public class TeamService {

	/** How far back finished tasks are counted. */
	private static final Duration COMPLETED_PERIOD = Duration.ofDays(30);

	static final Map<String, Comparator<TeamMember>> SORTS = Map.of(
			"name", Comparator.comparing(TeamMember::fullName, String.CASE_INSENSITIVE_ORDER),
			"openTasks", Comparator.comparingLong(TeamMember::openTasks),
			"overdueTasks", Comparator.comparingLong(TeamMember::overdueTasks),
			"completedTasks", Comparator.comparingLong(TeamMember::completedTasks),
			"estimatedMinutes", Comparator.comparingLong(TeamMember::estimatedMinutes),
			"workload", Comparator.comparing(TeamMember::workload));

	private final ProjectDirectory projects;
	private final TaskStatistics tasks;
	private final UserDirectory users;
	private final Clock clock;

	public TeamService(ProjectDirectory projects, TaskStatistics tasks, UserDirectory users, Clock clock) {
		this.projects = projects;
		this.tasks = tasks;
		this.users = users;
		this.clock = clock;
	}

	public PageResponse<TeamMember> team(String q, Long projectId, int page, int size, String sort, CurrentUser actor) {
		if (page < 0 || size < 1 || size > PageQuery.MAX_PAGE_SIZE) {
			throw new BadRequestException("page must be ≥ 0 and size between 1 and " + PageQuery.MAX_PAGE_SIZE + ".");
		}
		Comparator<TeamMember> order = order(sort);

		Map<Long, ProjectInfo> visible = projects.visibleLiveProjects(actor).stream()
				.collect(Collectors.toMap(ProjectInfo::id, Function.identity()));
		if (projectId != null) {
			ProjectInfo chosen = visible.get(projectId);
			if (chosen == null) {
				throw new NotFoundException("Project not found.");
			}
			visible = Map.of(projectId, chosen);
		}
		if (visible.isEmpty()) {
			return new PageResponse<>(List.of(), page, size, 0, 0);
		}

		Map<Long, List<MemberProject>> projectsByUser = new HashMap<>();
		for (ProjectMembership m : projects.memberships(visible.keySet())) {
			projectsByUser.computeIfAbsent(m.userId(), k -> new ArrayList<>())
					.add(new MemberProject(m.projectId(), visible.get(m.projectId()).name(), m.projectRole()));
		}
		Instant now = Instant.now(clock);
		Map<Long, AssigneeLoad> load = tasks.openByAssignee(visible.keySet(), now);
		Map<Long, Long> completed = tasks.completedByAssignee(visible.keySet(), now.minus(COMPLETED_PERIOD));
		Map<Long, UserSummary> people = users.findByIds(projectsByUser.keySet());

		String needle = q == null || q.isBlank() ? null : q.trim().toLowerCase(Locale.ROOT);
		List<TeamMember> rows = new ArrayList<>();
		projectsByUser.forEach((userId, memberOf) -> {
			UserSummary user = people.get(userId);
			if (user == null || (needle != null && !matches(user, needle))) {
				return;
			}
			memberOf.sort(Comparator.comparing(MemberProject::name, String.CASE_INSENSITIVE_ORDER));
			AssigneeLoad l = load.getOrDefault(userId, AssigneeLoad.NONE);
			rows.add(new TeamMember(userId, user.fullName(), user.email(), user.jobTitle(), user.role(), user.active(),
					List.copyOf(memberOf), l.open(), l.overdue(), completed.getOrDefault(userId, 0L), l.estimatedMinutes(),
					l.withoutEstimate(), Workload.status(l.open(), l.overdue())));
		});
		rows.sort(order.thenComparing(TeamMember::fullName, String.CASE_INSENSITIVE_ORDER)
				.thenComparingLong(TeamMember::userId));

		// long: a huge page number must not wrap around to a negative index.
		int from = (int) Math.min((long) page * size, rows.size());
		int to = Math.min(from + size, rows.size());
		return new PageResponse<>(List.copyOf(rows.subList(from, to)), page, size, rows.size(),
				(rows.size() + size - 1) / size);
	}

	private static boolean matches(UserSummary user, String needle) {
		return contains(user.fullName(), needle) || contains(user.email(), needle) || contains(user.jobTitle(), needle);
	}

	private static boolean contains(String value, String needle) {
		return value != null && value.toLowerCase(Locale.ROOT).contains(needle);
	}

	/** {@code name} (default) or another key of {@link #SORTS}, optionally {@code ,asc|desc}. */
	static Comparator<TeamMember> order(String sort) {
		if (sort == null || sort.isBlank()) {
			return SORTS.get("name");
		}
		String[] parts = sort.split(",", 2);
		Comparator<TeamMember> comparator = SORTS.get(parts[0].trim());
		if (comparator == null) {
			throw new BadRequestException("Cannot sort by '" + parts[0].trim() + "'.");
		}
		String direction = parts.length > 1 ? parts[1].trim().toLowerCase(Locale.ROOT) : "asc";
		return switch (direction) {
			case "asc" -> comparator;
			case "desc" -> comparator.reversed();
			default -> throw new BadRequestException("Sort direction must be 'asc' or 'desc'.");
		};
	}
}
