package com.taskflow.dashboard.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.ToLongFunction;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;

import com.taskflow.auth.api.UserDirectory;
import com.taskflow.auth.api.UserSummary;
import com.taskflow.common.security.CurrentUser;
import com.taskflow.dashboard.dto.ReportDtos.PersonTime;
import com.taskflow.dashboard.dto.ReportDtos.ProjectTime;
import com.taskflow.dashboard.dto.ReportDtos.TaskTimeRow;
import com.taskflow.dashboard.dto.ReportDtos.TimeReport;
import com.taskflow.project.api.ProjectDirectory;
import com.taskflow.project.api.ProjectInfo;
import com.taskflow.project.api.ProjectRef;
import com.taskflow.task.api.TaskEffort;
import com.taskflow.task.api.TaskStatistics;
import com.taskflow.task.api.TimeSpent;

/**
 * Recorded time per project, person and task. Unlike the other reports it covers only projects the caller manages, because
 * it shows how long single people worked: a project manager who is a plain member somewhere sees nothing of it.
 */
@Service
public class TimeReportService {

	static final int MAX_TASKS = 50;

	private final AnalyticsService analytics;
	private final ProjectDirectory projects;
	private final TaskStatistics tasks;
	private final UserDirectory users;
	private final Clock clock;

	public TimeReportService(AnalyticsService analytics, ProjectDirectory projects, TaskStatistics tasks,
			UserDirectory users, Clock clock) {
		this.analytics = analytics;
		this.projects = projects;
		this.tasks = tasks;
		this.users = users;
		this.clock = clock;
	}

	public TimeReport report(CurrentUser actor, LocalDate from, LocalDate to, ZoneId zone, Long projectId) {
		ReportService.requireReportRole(actor);
		DateRange range = DateRange.resolve(from, to, zone, clock, ReportService.DEFAULT_DAYS);
		Map<Long, String> names = projects
				.viewable(analytics.scope(actor, projectId).stream().map(ProjectInfo::id).toList(), actor).values().stream()
				.filter(ProjectRef::canManage).collect(Collectors.toMap(ProjectRef::id, ProjectRef::name));
		List<TimeSpent> spent = tasks.timeSpent(names.keySet(), range.start(), range.end());

		List<ProjectTime> byProject = groups(spent, TimeSpent::projectId).entrySet().stream()
				.map(e -> new ProjectTime(e.getKey(), names.get(e.getKey()), seconds(e.getValue()),
						distinct(e.getValue(), TimeSpent::userId)))
				.sorted(Comparator.comparingLong(ProjectTime::trackedSeconds).reversed().thenComparing(ProjectTime::name)
						.thenComparingLong(ProjectTime::id))
				.toList();

		Map<Long, List<TimeSpent>> perPerson = groups(spent, TimeSpent::userId);
		Map<Long, UserSummary> people = perPerson.isEmpty() ? Map.of() : users.findByIds(perPerson.keySet());
		List<PersonTime> byPerson = perPerson.entrySet().stream()
				.map(e -> new PersonTime(e.getKey(),
						people.containsKey(e.getKey()) ? people.get(e.getKey()).fullName() : "Unknown user",
						seconds(e.getValue()), distinct(e.getValue(), TimeSpent::taskId)))
				.sorted(Comparator.comparingLong(PersonTime::trackedSeconds).reversed().thenComparing(PersonTime::fullName)
						.thenComparingLong(PersonTime::userId))
				.toList();

		return new TimeReport(Instant.now(clock), zone.getId(), range.from(), range.to(), seconds(spent), byProject,
				byPerson, topTasks(spent, names));
	}

	private List<TaskTimeRow> topTasks(List<TimeSpent> spent, Map<Long, String> projectNames) {
		record Row(long taskId, long projectId, long seconds) {
		}
		List<Row> top = groups(spent, TimeSpent::taskId).entrySet().stream()
				.map(e -> new Row(e.getKey(), e.getValue().get(0).projectId(), seconds(e.getValue())))
				.sorted(Comparator.comparingLong(Row::seconds).reversed().thenComparingLong(Row::taskId))
				.limit(MAX_TASKS).toList();
		Map<Long, TaskEffort> effort = tasks.effort(top.stream().map(Row::taskId).toList());
		return top.stream().map(r -> {
			TaskEffort e = effort.get(r.taskId());
			return new TaskTimeRow(r.taskId(), e.title(), r.projectId(), projectNames.get(r.projectId()), r.seconds(),
					e.estimatedMinutes(), e.seconds());
		}).toList();
	}

	private static Map<Long, List<TimeSpent>> groups(List<TimeSpent> spent, Function<TimeSpent, Long> key) {
		return spent.stream().collect(Collectors.groupingBy(key));
	}

	private static long seconds(List<TimeSpent> spent) {
		return spent.stream().mapToLong(TimeSpent::seconds).sum();
	}

	private static long distinct(List<TimeSpent> spent, ToLongFunction<TimeSpent> key) {
		return spent.stream().mapToLong(key).distinct().count();
	}
}
