package com.taskflow.dashboard.service;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.stereotype.Service;

import com.taskflow.auth.api.UserDirectory;
import com.taskflow.auth.api.UserSummary;
import com.taskflow.common.cache.CacheProperties;
import com.taskflow.common.cache.ProjectCache;
import com.taskflow.common.security.CurrentUser;
import com.taskflow.dashboard.dto.AnalyticsDtos.Effort;
import com.taskflow.dashboard.dto.AnalyticsDtos.TrendPoint;
import com.taskflow.dashboard.dto.DashboardDtos.WorkloadRow;
import com.taskflow.dashboard.dto.DashboardDtos.WorkloadStatus;
import com.taskflow.dashboard.dto.InsightDtos.DashboardInsights;
import com.taskflow.dashboard.dto.InsightDtos.EffortComparison;
import com.taskflow.dashboard.dto.InsightDtos.ProjectEffort;
import com.taskflow.dashboard.dto.InsightDtos.ProjectRisk;
import com.taskflow.dashboard.dto.InsightDtos.ProjectRisks;
import com.taskflow.dashboard.dto.InsightDtos.TaskItem;
import com.taskflow.dashboard.dto.InsightDtos.TaskList;
import com.taskflow.dashboard.dto.InsightDtos.WorkloadCount;
import com.taskflow.project.api.ProjectDirectory;
import com.taskflow.project.api.ProjectInfo;
import com.taskflow.task.api.CompletedEffort;
import com.taskflow.task.api.ProjectTaskCounts;
import com.taskflow.task.api.ProjectTimestamp;
import com.taskflow.task.api.TaskRecord;
import com.taskflow.task.api.TaskStatistics;
import com.taskflow.task.api.TaskStatisticsSnapshot.AssigneeLoad;

/**
 * The lists and trends of the dashboard: what needs attention, and how the work develops. The same projects, rules and
 * lifetime in Redis as {@link DashboardService}, so the figures of the two agree.
 */
@Service
public class DashboardInsightsService {

	/** Rows of each list; the total says how many there are. */
	static final int MAX_ROWS = 5;
	/** Today and the six days after it. */
	static final int UPCOMING_DAYS = 7;
	static final int WEEKS = 8;
	static final int MONTHS = 6;
	/** Overdue tasks have no earliest due date. */
	static final Instant ANY_TIME = Instant.EPOCH;

	private final ProjectDirectory projects;
	private final TaskStatistics tasks;
	private final UserDirectory users;
	private final ProjectCache cache;
	private final CacheProperties ttl;
	private final Clock clock;

	public DashboardInsightsService(ProjectDirectory projects, TaskStatistics tasks, UserDirectory users, ProjectCache cache,
			CacheProperties ttl, Clock clock) {
		this.projects = projects;
		this.tasks = tasks;
		this.users = users;
		this.cache = cache;
		this.ttl = ttl;
		this.clock = clock;
	}

	/** Cached like {@link DashboardService#summary}. Newly recorded time shows when the copy expires. */
	public DashboardInsights insights(CurrentUser actor, ZoneId zone) {
		List<ProjectInfo> visible = projects.visibleLiveProjects(actor);
		return cache.get("dashboard:insights:user:" + actor.id(), ttl.dashboardTtl(),
				DashboardService.cacheScope(visible, zone, LocalDate.ofInstant(Instant.now(clock), zone)),
				visible.stream().map(ProjectInfo::id).toList(), DashboardInsights.class, () -> compute(actor.id(), visible, zone));
	}

	private DashboardInsights compute(long userId, List<ProjectInfo> visible, ZoneId zone) {
		Instant now = Instant.now(clock);
		LocalDate today = LocalDate.ofInstant(now, zone);
		Map<Long, ProjectInfo> byId = visible.stream().collect(Collectors.toMap(ProjectInfo::id, Function.identity()));
		Set<Long> ids = byId.keySet();

		Due mine = due(ids, userId, ANY_TIME, startOf(today.plusDays(1), zone), now);
		Due upcoming = due(ids, null, now, startOf(today.plusDays(UPCOMING_DAYS), zone), now);
		Due overdue = due(ids, null, ANY_TIME, now, now);
		Map<Long, AssigneeLoad> load = tasks.openByAssignee(ids, now);
		Set<Long> team = new HashSet<>(ids.isEmpty() ? Set.of() : projects.memberUserIds(ids));
		team.addAll(load.keySet());
		Map<Long, UserSummary> people = people(team, mine, upcoming, overdue);

		List<LocalDate> weeks = starts(today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)), WEEKS, d -> d.minusWeeks(1));
		List<LocalDate> months = starts(today.withDayOfMonth(1), MONTHS, d -> d.minusMonths(1));
		Instant since = startOf(Stream.of(weeks.get(0), months.get(0)).min(Comparator.naturalOrder()).orElseThrow(), zone);
		Instant until = startOf(today.plusDays(1), zone);
		List<ProjectTimestamp> created = tasks.createdBetween(ids, since, until);
		List<ProjectTimestamp> completed = tasks.completedBetween(ids, since, until);

		return new DashboardInsights(now, zone.getId(), mine.list(byId, people, now), upcoming.list(byId, people, now),
				overdue.list(byId, people, now), trend(weeks, today, zone, created, completed),
				trend(months, today, zone, created, completed),
				workload(DashboardService.everybodysWorkload(team, people, load)), risks(visible, today, now),
				effort(byId, tasks.completedEffort(ids, now.minus(DashboardService.COMPLETION_WINDOW), now)));
	}

	/** Unfinished tasks due in a period: how many, and the first few. */
	private record Due(long total, long overdue, List<TaskRecord> first) {

		TaskList list(Map<Long, ProjectInfo> projects, Map<Long, UserSummary> people, Instant now) {
			return new TaskList(total, overdue, first.stream().map(t -> {
				UserSummary assignee = t.assigneeUserId() == null ? null : people.get(t.assigneeUserId());
				return new TaskItem(t.id(), t.title(), t.projectId(), projects.get(t.projectId()).name(), t.assigneeUserId(),
						assignee == null ? null : assignee.fullName(), t.status(), t.priority(), t.dueAt(), t.dueAt().isBefore(now));
			}).toList());
		}
	}

	private Due due(Set<Long> projectIds, Long assigneeUserId, Instant from, Instant to, Instant now) {
		long overdue = from.isBefore(now) ? tasks.countDue(projectIds, assigneeUserId, from, now) : 0;
		return new Due(to.equals(now) ? overdue : tasks.countDue(projectIds, assigneeUserId, from, to), overdue,
				tasks.tasksDue(projectIds, assigneeUserId, from, to, null, MAX_ROWS));
	}

	private Map<Long, UserSummary> people(Set<Long> team, Due... lists) {
		Set<Long> ids = new HashSet<>(team);
		Arrays.stream(lists).flatMap(list -> list.first().stream()).map(TaskRecord::assigneeUserId).filter(Objects::nonNull)
				.forEach(ids::add);
		return ids.isEmpty() ? Map.of() : users.findByIds(ids);
	}

	/** The first days of the last {@code count} periods, oldest first. */
	private static List<LocalDate> starts(LocalDate current, int count, UnaryOperator<LocalDate> previous) {
		List<LocalDate> starts = new ArrayList<>(Stream.iterate(current, previous).limit(count).toList());
		Collections.reverse(starts);
		return starts;
	}

	/** One point per period; the running one ends today. */
	static List<TrendPoint> trend(List<LocalDate> starts, LocalDate today, ZoneId zone, List<ProjectTimestamp> created,
			List<ProjectTimestamp> completed) {
		List<TrendPoint> points = new ArrayList<>();
		for (int i = 0; i < starts.size(); i++) {
			LocalDate end = i + 1 < starts.size() ? starts.get(i + 1).minusDays(1) : today;
			Instant from = startOf(starts.get(i), zone);
			Instant to = startOf(end.plusDays(1), zone);
			points.add(new TrendPoint(starts.get(i), end, count(created, from, to), count(completed, from, to)));
		}
		return points;
	}

	private static long count(Collection<ProjectTimestamp> events, Instant from, Instant to) {
		return events.stream().filter(e -> !e.at().isBefore(from) && e.at().isBefore(to)).count();
	}

	private static List<WorkloadCount> workload(List<WorkloadRow> everybody) {
		return Arrays.stream(WorkloadStatus.values())
				.map(status -> new WorkloadCount(status, everybody.stream().filter(p -> p.status() == status).count())).toList();
	}

	/** Most overdue tasks first, then the earliest end date. */
	private ProjectRisks risks(List<ProjectInfo> visible, LocalDate today, Instant now) {
		List<Long> ids = visible.stream().map(ProjectInfo::id).toList();
		Map<Long, ProjectTaskCounts> counts = tasks.countsByProject(ids, now);
		Map<Long, Map<String, Long>> statuses = tasks.statusByProject(ids);
		List<ProjectRisk> risks = visible.stream()
				.filter(p -> DashboardService.atRisk(p, counts.get(p.id()).overdue() > 0, today))
				.map(p -> {
					ProjectTaskCounts c = counts.get(p.id());
					return new ProjectRisk(p.id(), p.name(), p.endDate(), DashboardService.endDatePassed(p, today), c.overdue(),
							statuses.getOrDefault(p.id(), Map.of()).getOrDefault("BLOCKED", 0L), c.open(), ProjectRows.progress(c));
				})
				.sorted(Comparator.comparingLong(ProjectRisk::overdueTasks).reversed()
						.thenComparing(ProjectRisk::endDate, Comparator.nullsLast(Comparator.naturalOrder()))
						.thenComparingLong(ProjectRisk::id))
				.toList();
		return new ProjectRisks(risks.size(), risks.stream().limit(MAX_ROWS).toList());
	}

	private static EffortComparison effort(Map<Long, ProjectInfo> projects, List<CompletedEffort> completed) {
		Map<Long, List<CompletedEffort>> byProject = completed.stream().collect(Collectors.groupingBy(CompletedEffort::projectId));
		List<ProjectEffort> rows = byProject.entrySet().stream().map(e -> {
			Effort effort = CompletedWork.effort(e.getValue());
			return new ProjectEffort(e.getKey(), projects.get(e.getKey()).name(), effort.tasks(), effort.estimatedMinutes(),
					effort.trackedSeconds());
		}).filter(e -> e.tasks() > 0)
				.sorted(Comparator.comparingLong(ProjectEffort::estimatedMinutes).reversed().thenComparingLong(ProjectEffort::id))
				.limit(MAX_ROWS).toList();
		return new EffortComparison(CompletedWork.effort(completed), rows);
	}

	private static Instant startOf(LocalDate day, ZoneId zone) {
		return day.atStartOfDay(zone).toInstant();
	}
}
