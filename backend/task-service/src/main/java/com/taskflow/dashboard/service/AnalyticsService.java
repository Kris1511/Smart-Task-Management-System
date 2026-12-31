package com.taskflow.dashboard.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;

import com.taskflow.auth.api.UserDirectory;
import com.taskflow.auth.api.UserSummary;
import com.taskflow.common.error.Exceptions.NotFoundException;
import com.taskflow.common.security.CurrentUser;
import com.taskflow.dashboard.dto.AnalyticsDtos.AnalyticsSummary;
import com.taskflow.dashboard.dto.AnalyticsDtos.Granularity;
import com.taskflow.dashboard.dto.AnalyticsDtos.Performance;
import com.taskflow.dashboard.dto.AnalyticsDtos.ProjectRow;
import com.taskflow.dashboard.dto.AnalyticsDtos.Totals;
import com.taskflow.dashboard.dto.AnalyticsDtos.TrendPoint;
import com.taskflow.dashboard.dto.DashboardDtos.PriorityCount;
import com.taskflow.dashboard.dto.DashboardDtos.StatusCount;
import com.taskflow.project.api.ProjectDirectory;
import com.taskflow.project.api.ProjectInfo;
import com.taskflow.project.api.ProjectRef;
import com.taskflow.task.api.ProjectTimestamp;
import com.taskflow.task.api.TaskStatistics;
import com.taskflow.task.api.TaskStatisticsSnapshot;

/**
 * Analytics (SRS: completion trends, overdue counts, priority distribution, workload, project progress) over
 * the projects the caller can see, or one of them. Trends use the viewer's time zone.
 */
@Service
public class AnalyticsService {

	static final int DEFAULT_DAYS = 30;
	/** Up to this many days the trend has one point per day; longer periods use 7-day buckets. */
	static final int DAILY_MAX_DAYS = 92;

	private final ProjectDirectory projects;
	private final TaskStatistics tasks;
	private final UserDirectory users;
	private final ProjectRows projectRows;
	private final Clock clock;

	public AnalyticsService(ProjectDirectory projects, TaskStatistics tasks, UserDirectory users,
			ProjectRows projectRows, Clock clock) {
		this.projects = projects;
		this.tasks = tasks;
		this.users = users;
		this.projectRows = projectRows;
		this.clock = clock;
	}

	public AnalyticsSummary analytics(CurrentUser actor, LocalDate from, LocalDate to, ZoneId zone, Long projectId) {
		DateRange range = DateRange.resolve(from, to, zone, clock, DEFAULT_DAYS);
		Instant now = Instant.now(clock);
		List<ProjectInfo> scope = scope(actor, projectId);
		List<Long> ids = scope.stream().map(ProjectInfo::id).toList();

		TaskStatisticsSnapshot snapshot = tasks.snapshot(ids, now, range.start());
		List<ProjectTimestamp> created = tasks.createdBetween(ids, range.start(), range.end());
		List<ProjectTimestamp> completed = tasks.completedBetween(ids, range.start(), range.end());
		List<ProjectRow> rows = projectRows.rows(scope, now, created, completed);

		Set<Long> people = new HashSet<>(ids.isEmpty() ? Set.of() : projects.memberUserIds(ids));
		people.addAll(snapshot.openByAssignee().keySet());
		Map<Long, UserSummary> directory = people.isEmpty() ? Map.of() : users.findByIds(people);

		long open = rows.stream().mapToLong(ProjectRow::open).sum();
		Granularity granularity = range.days() <= DAILY_MAX_DAYS ? Granularity.DAY : Granularity.WEEK;
		return new AnalyticsSummary(now, zone.getId(), range.from(), range.to(), granularity,
				new Totals(created.size(), completed.size(), open, snapshot.overdue()),
				trend(range, granularity, created, completed),
				snapshot.byStatus().entrySet().stream().map(e -> new StatusCount(e.getKey(), e.getValue())).toList(),
				snapshot.openByPriority().entrySet().stream().map(e -> new PriorityCount(e.getKey(), e.getValue())).toList(),
				rows,
				DashboardService.workload(people, directory, snapshot.openByAssignee()),
				performance(ids, range));
	}

	private Performance performance(List<Long> ids, DateRange range) {
		DateRange before = range.before();
		CompletedWork work = CompletedWork.of(tasks.completions(ids, range.start(), range.end()));
		return new Performance(tasks.createdBetween(ids, before.start(), before.end()).size(),
				tasks.completedBetween(ids, before.start(), before.end()).size(), work.averageDays(), work.onTime(), work.late(),
				work.onTimeRate(), CompletedWork.effort(tasks.completedEffort(ids, range.start(), range.end())));
	}

	/** The visible live projects, or the one asked for (404 if the caller cannot see it). */
	List<ProjectInfo> scope(CurrentUser actor, Long projectId) {
		List<ProjectInfo> visible = projects.visibleLiveProjects(actor);
		if (projectId == null) {
			return visible;
		}
		Map<Long, ProjectInfo> byId = visible.stream().collect(Collectors.toMap(ProjectInfo::id, Function.identity()));
		ProjectInfo chosen = byId.get(projectId);
		if (chosen == null) {
			throw new NotFoundException("Project not found.");
		}
		return List.of(chosen);
	}

	/**
	 * The projects of {@link #scope} that the caller manages: a project manager can be a plain member elsewhere. For
	 * figures about single people.
	 */
	List<ProjectInfo> managed(CurrentUser actor, Long projectId) {
		List<ProjectInfo> scope = scope(actor, projectId);
		Map<Long, ProjectRef> refs = projects.viewable(scope.stream().map(ProjectInfo::id).toList(), actor);
		return scope.stream().filter(p -> refs.containsKey(p.id()) && refs.get(p.id()).canManage()).toList();
	}

	/** Every bucket of the period is present, including empty ones. */
	static List<TrendPoint> trend(DateRange range, Granularity granularity, Collection<ProjectTimestamp> created,
			Collection<ProjectTimestamp> completed) {
		int size = granularity == Granularity.DAY ? 1 : 7;
		int buckets = (int) ((range.days() + size - 1) / size);
		long[] createdCounts = new long[buckets];
		long[] completedCounts = new long[buckets];
		created.forEach(e -> createdCounts[bucket(range, e.at(), size)]++);
		completed.forEach(e -> completedCounts[bucket(range, e.at(), size)]++);
		List<TrendPoint> points = new ArrayList<>(buckets);
		for (int i = 0; i < buckets; i++) {
			LocalDate start = range.from().plusDays((long) i * size);
			LocalDate end = start.plusDays(size - 1L);
			points.add(new TrendPoint(start, end.isAfter(range.to()) ? range.to() : end, createdCounts[i], completedCounts[i]));
		}
		return points;
	}

	private static int bucket(DateRange range, Instant at, int size) {
		return (int) (ChronoUnit.DAYS.between(range.from(), range.localDate(at)) / size);
	}
}
