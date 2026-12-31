package com.taskflow.dashboard.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;

import com.taskflow.auth.api.UserDirectory;
import com.taskflow.auth.api.UserSummary;
import com.taskflow.common.security.CurrentUser;
import com.taskflow.dashboard.dto.ReportDtos.PersonProductivity;
import com.taskflow.dashboard.dto.ReportDtos.ProductivityReport;
import com.taskflow.dashboard.dto.ReportDtos.ProductivityTotals;
import com.taskflow.project.api.ProjectDirectory;
import com.taskflow.project.api.ProjectInfo;
import com.taskflow.task.api.TaskCompletion;
import com.taskflow.task.api.TaskStatistics;
import com.taskflow.task.api.TaskStatisticsSnapshot.AssigneeLoad;
import com.taskflow.task.api.TimeSpent;

/**
 * What each person finished in a period. Like recorded time it is about single people, so it covers only the projects the
 * caller manages.
 */
@Service
public class ProductivityService {

	private final AnalyticsService analytics;
	private final ProjectDirectory projects;
	private final TaskStatistics tasks;
	private final UserDirectory users;
	private final Clock clock;

	public ProductivityService(AnalyticsService analytics, ProjectDirectory projects, TaskStatistics tasks, UserDirectory users,
			Clock clock) {
		this.analytics = analytics;
		this.projects = projects;
		this.tasks = tasks;
		this.users = users;
		this.clock = clock;
	}

	public ProductivityReport report(CurrentUser actor, LocalDate from, LocalDate to, ZoneId zone, Long projectId) {
		ReportService.requireReportRole(actor);
		DateRange range = DateRange.resolve(from, to, zone, clock, ReportService.DEFAULT_DAYS);
		return report(analytics.managed(actor, projectId), range);
	}

	ProductivityReport report(List<ProjectInfo> managed, DateRange range) {
		Instant now = Instant.now(clock);
		List<Long> ids = managed.stream().map(ProjectInfo::id).toList();
		List<TaskCompletion> completed = tasks.completions(ids, range.start(), range.end());
		Map<Long, List<TaskCompletion>> completedBy = completed.stream().filter(c -> c.assigneeUserId() != null)
				.collect(Collectors.groupingBy(TaskCompletion::assigneeUserId));
		Map<Long, AssigneeLoad> load = tasks.openByAssignee(ids, now);
		Map<Long, Long> seconds = tasks.timeSpent(ids, range.start(), range.end()).stream()
				.collect(Collectors.groupingBy(TimeSpent::userId, Collectors.summingLong(TimeSpent::seconds)));

		Set<Long> people = new HashSet<>(ids.isEmpty() ? Set.of() : projects.memberUserIds(ids));
		people.addAll(completedBy.keySet());
		people.addAll(load.keySet());
		people.addAll(seconds.keySet());
		Map<Long, UserSummary> directory = people.isEmpty() ? Map.of() : users.findByIds(people);
		List<PersonProductivity> rows = people.stream().map(id -> {
			UserSummary user = directory.get(id);
			CompletedWork work = CompletedWork.of(completedBy.getOrDefault(id, List.of()));
			AssigneeLoad open = load.getOrDefault(id, AssigneeLoad.NONE);
			return new PersonProductivity(id, user == null ? "Unknown user" : user.fullName(), user == null ? null : user.jobTitle(),
					user != null && user.active(), work.tasks(), work.onTime(), work.late(), work.onTimeRate(), work.averageDays(),
					open.open(), open.overdue(), seconds.getOrDefault(id, 0L));
		}).filter(p -> p.active() || p.completed() > 0 || p.openTasks() > 0 || p.trackedSeconds() > 0)
				.sorted(Comparator.comparingLong(PersonProductivity::completed).reversed()
						.thenComparing(PersonProductivity::fullName, String.CASE_INSENSITIVE_ORDER)
						.thenComparingLong(PersonProductivity::userId))
				.toList();

		CompletedWork all = CompletedWork.of(completed);
		long assigned = rows.stream().mapToLong(PersonProductivity::completed).sum();
		return new ProductivityReport(now, range.zone().getId(), range.from(), range.to(),
				new ProductivityTotals(all.tasks(), all.tasks() - assigned, all.onTime(), all.late(), all.onTimeRate(),
						all.averageDays(), seconds.values().stream().mapToLong(Long::longValue).sum()),
				rows);
	}
}
