package com.taskflow.dashboard.service;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;

import com.taskflow.auth.api.UserDirectory;
import com.taskflow.auth.api.UserSummary;
import com.taskflow.common.cache.CacheProperties;
import com.taskflow.common.cache.ProjectCache;
import com.taskflow.common.error.Exceptions.BadRequestException;
import com.taskflow.common.security.CurrentUser;
import com.taskflow.dashboard.dto.DashboardDtos.ActivityCell;
import com.taskflow.dashboard.dto.DashboardDtos.DashboardSummary;
import com.taskflow.dashboard.dto.DashboardDtos.Kpis;
import com.taskflow.dashboard.dto.DashboardDtos.PriorityCount;
import com.taskflow.dashboard.dto.DashboardDtos.StatusCount;
import com.taskflow.dashboard.dto.DashboardDtos.TeamActivity;
import com.taskflow.dashboard.dto.DashboardDtos.WorkloadRow;
import com.taskflow.dashboard.dto.DashboardDtos.WorkloadStatus;
import com.taskflow.project.api.ProjectDirectory;
import com.taskflow.project.api.ProjectInfo;
import com.taskflow.task.api.TaskStatistics;
import com.taskflow.task.api.TaskStatisticsSnapshot;
import com.taskflow.task.api.TaskStatisticsSnapshot.AssigneeLoad;

/**
 * FR-07 dashboard. Everything is computed from the projects the caller can see (ADMIN: all live
 * projects; others: projects they are a member of), using only the other modules' public contracts.
 */
@Service
public class DashboardService {

	static final int ACTIVITY_DAYS = 7;
	static final Duration COMPLETION_WINDOW = Duration.ofDays(30);
	static final int MAX_WORKLOAD_ROWS = 10;

	private final ProjectDirectory projects;
	private final TaskStatistics tasks;
	private final UserDirectory users;
	private final ProjectCache cache;
	private final CacheProperties ttl;
	private final Clock clock;

	public DashboardService(ProjectDirectory projects, TaskStatistics tasks, UserDirectory users, ProjectCache cache,
			CacheProperties ttl, Clock clock) {
		this.projects = projects;
		this.tasks = tasks;
		this.users = users;
		this.cache = cache;
		this.ttl = ttl;
		this.clock = clock;
	}

	/** Parses an IANA zone such as "Asia/Kolkata"; blank means UTC. */
	public static ZoneId parseZone(String tz) {
		if (tz == null || tz.isBlank()) {
			return ZoneId.of("UTC");
		}
		if (tz.length() > 64) {
			throw new BadRequestException("tz must be an IANA time zone such as Europe/London.");
		}
		try {
			return ZoneId.of(tz.trim());
		} catch (DateTimeException e) {
			throw new BadRequestException("tz must be an IANA time zone such as Europe/London.");
		}
	}

	/**
	 * Cached for a short time. Which projects the caller can see is asked every time and is part of the cached copy's
	 * scope, so losing access to a project, or a project's new status or end date, shows at once.
	 */
	public DashboardSummary summary(CurrentUser actor, ZoneId zone) {
		LocalDate today = LocalDate.ofInstant(Instant.now(clock), zone);
		List<ProjectInfo> visible = projects.visibleLiveProjects(actor);
		String scope = zone.getId() + ' ' + today + visible.stream().sorted(Comparator.comparingLong(ProjectInfo::id))
				.map(p -> "\n" + p.id() + ' ' + p.status() + ' ' + p.endDate()).collect(Collectors.joining());
		return cache.get("dashboard:user:" + actor.id(), ttl.dashboardTtl(), scope,
				visible.stream().map(ProjectInfo::id).toList(), DashboardSummary.class, () -> compute(visible, zone));
	}

	private DashboardSummary compute(List<ProjectInfo> visible, ZoneId zone) {
		Instant now = Instant.now(clock);
		LocalDate today = LocalDate.ofInstant(now, zone);
		List<Long> projectIds = visible.stream().map(ProjectInfo::id).toList();
		TaskStatisticsSnapshot stats = tasks.snapshot(projectIds, now, now.minus(COMPLETION_WINDOW));
		Set<Long> memberIds = projectIds.isEmpty() ? Set.of() : projects.memberUserIds(projectIds);

		Set<Long> people = new HashSet<>(memberIds);
		people.addAll(stats.openByAssignee().keySet());
		Map<Long, UserSummary> directory = people.isEmpty() ? Map.of() : users.findByIds(people);

		Kpis kpis = new Kpis(
				visible.stream().filter(ProjectInfo::active).count(),
				utilization(memberIds, directory, stats.openByAssignee()),
				stats.averageCompletionDays() == null ? null : round(stats.averageCompletionDays(), 1),
				visible.stream().filter(p -> atRisk(p, stats, today)).count());

		return new DashboardSummary(now, zone.getId(), kpis, stats.overdue(),
				stats.byStatus().entrySet().stream().map(e -> new StatusCount(e.getKey(), e.getValue())).toList(),
				stats.openByPriority().entrySet().stream().map(e -> new PriorityCount(e.getKey(), e.getValue())).toList(),
				activity(projectIds, today, zone),
				workload(people, directory, stats.openByAssignee()));
	}

	/** An active project is at risk when it has overdue tasks or its end date has passed. */
	static boolean atRisk(ProjectInfo project, TaskStatisticsSnapshot stats, LocalDate today) {
		if (!project.active()) {
			return false;
		}
		return stats.projectsWithOverdue().contains(project.id())
				|| (project.endDate() != null && project.endDate().isBefore(today));
	}

	/** Share of active team members with at least one unfinished task; null when there is no active member. */
	static Double utilization(Set<Long> memberIds, Map<Long, UserSummary> directory, Map<Long, AssigneeLoad> load) {
		long activeMembers = 0;
		long busy = 0;
		for (long id : memberIds) {
			UserSummary user = directory.get(id);
			if (user == null || !user.active()) {
				continue;
			}
			activeMembers++;
			AssigneeLoad l = load.get(id);
			if (l != null && l.open() > 0) {
				busy++;
			}
		}
		return activeMembers == 0 ? null : round((double) busy / activeMembers, 4);
	}

	/** Hourly buckets for the last {@value #ACTIVITY_DAYS} local days (today included), compared with the 7 before. */
	TeamActivity activity(List<Long> projectIds, LocalDate today, ZoneId zone) {
		LocalDate from = today.minusDays(ACTIVITY_DAYS - 1L);
		Instant start = from.atStartOfDay(zone).toInstant();
		Instant end = today.plusDays(1).atStartOfDay(zone).toInstant();
		Instant previousStart = from.minusDays(ACTIVITY_DAYS).atStartOfDay(zone).toInstant();
		if (projectIds.isEmpty()) {
			return new TeamActivity(from, today, 0, null, List.of());
		}
		List<Instant> current = tasks.activityTimes(projectIds, start, end);
		long previous = tasks.activityTimes(projectIds, previousStart, start).size();

		// Keyed by local time, so the repeated hour when clocks go back is one bucket, not two.
		Map<LocalDateTime, Long> buckets = new TreeMap<>();
		for (Instant t : current) {
			buckets.merge(t.atZone(zone).toLocalDateTime().truncatedTo(ChronoUnit.HOURS), 1L, Long::sum);
		}
		List<ActivityCell> cells = buckets.entrySet().stream()
				.map(e -> new ActivityCell(e.getKey().toLocalDate(), e.getKey().getHour(), e.getValue()))
				.toList();
		Double change = previous == 0 ? null : round((double) (current.size() - previous) / previous, 4);
		return new TeamActivity(from, today, current.size(), change, cells);
	}

	/** Busiest first: workload status, then open tasks, then name. Inactive users appear only while they hold open tasks. */
	static List<WorkloadRow> workload(Set<Long> people, Map<Long, UserSummary> directory, Map<Long, AssigneeLoad> load) {
		List<WorkloadRow> rows = new ArrayList<>();
		for (long id : people) {
			UserSummary user = directory.get(id);
			if (user == null) {
				continue;
			}
			AssigneeLoad l = load.getOrDefault(id, new AssigneeLoad(0, 0));
			if (!user.active() && l.open() == 0) {
				continue;
			}
			rows.add(new WorkloadRow(id, user.fullName(), user.jobTitle(), user.active(), l.open(), l.overdue(),
					Workload.status(l.open(), l.overdue())));
		}
		rows.sort(Comparator.comparing(WorkloadRow::status).reversed()
				.thenComparing(Comparator.comparingLong(WorkloadRow::activeTasks).reversed())
				.thenComparing(WorkloadRow::fullName, String.CASE_INSENSITIVE_ORDER)
				.thenComparingLong(WorkloadRow::userId));
		return rows.size() > MAX_WORKLOAD_ROWS ? List.copyOf(rows.subList(0, MAX_WORKLOAD_ROWS)) : rows;
	}

	private static double round(double value, int decimals) {
		double scale = Math.pow(10, decimals);
		return Math.round(value * scale) / scale;
	}
}
