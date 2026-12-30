package com.taskflow.dashboard.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;

import com.taskflow.auth.api.UserDirectory;
import com.taskflow.auth.api.UserSummary;
import com.taskflow.common.error.Exceptions.BadRequestException;
import com.taskflow.common.error.Exceptions.ForbiddenException;
import com.taskflow.common.security.CurrentUser;
import com.taskflow.common.security.Role;
import com.taskflow.dashboard.dto.AnalyticsDtos.ProjectRow;
import com.taskflow.dashboard.dto.AnalyticsDtos.Totals;
import com.taskflow.dashboard.dto.ReportDtos.CsvFile;
import com.taskflow.dashboard.dto.ReportDtos.ProjectReport;
import com.taskflow.project.api.ProjectInfo;
import com.taskflow.task.api.TaskRecord;
import com.taskflow.task.api.TaskStatistics;

/**
 * Reports for a date range (SRS: date-range filters, downloadable project and task summaries), for
 * administrators (every live project) and project managers (their projects). The URL rule and
 * {@code @PreAuthorize} also guard this; the check here keeps the service safe on its own.
 */
@Service
public class ReportService {

	static final int DEFAULT_DAYS = 30;
	static final int MAX_TASK_ROWS = 10_000;
	private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

	private final AnalyticsService analytics;
	private final ProjectRows projectRows;
	private final TaskStatistics tasks;
	private final UserDirectory users;
	private final Clock clock;

	public ReportService(AnalyticsService analytics, ProjectRows projectRows, TaskStatistics tasks, UserDirectory users,
			Clock clock) {
		this.analytics = analytics;
		this.projectRows = projectRows;
		this.tasks = tasks;
		this.users = users;
		this.clock = clock;
	}

	public ProjectReport projectReport(CurrentUser actor, LocalDate from, LocalDate to, ZoneId zone, Long projectId) {
		requireReportRole(actor);
		DateRange range = DateRange.resolve(from, to, zone, clock, DEFAULT_DAYS);
		Instant now = Instant.now(clock);
		List<ProjectRow> rows = projectRows.rows(analytics.scope(actor, projectId), range, now);
		Totals totals = new Totals(
				rows.stream().mapToLong(ProjectRow::createdInPeriod).sum(),
				rows.stream().mapToLong(ProjectRow::completedInPeriod).sum(),
				rows.stream().mapToLong(ProjectRow::open).sum(),
				rows.stream().mapToLong(ProjectRow::overdue).sum());
		return new ProjectReport(now, zone.getId(), range.from(), range.to(), totals, rows);
	}

	public CsvFile projectCsv(CurrentUser actor, LocalDate from, LocalDate to, ZoneId zone, Long projectId) {
		ProjectReport report = projectReport(actor, from, to, zone, projectId);
		Csv csv = new Csv().row("Project ID", "Project", "Status", "Start date", "End date", "Created in period",
				"Completed in period", "Total tasks", "Done", "Open", "Overdue", "Progress %");
		for (ProjectRow r : report.projects()) {
			csv.row(r.id(), r.name(), r.status(), r.startDate(), r.endDate(), r.createdInPeriod(), r.completedInPeriod(),
					r.total(), r.done(), r.open(), r.overdue(), r.progress() == null ? null : Math.round(r.progress() * 100));
		}
		return new CsvFile(filename("projects", report.from(), report.to()), csv.bytes());
	}

	/** Tasks that were unfinished at some point in the period (open during it, or completed in it). */
	public CsvFile taskCsv(CurrentUser actor, LocalDate from, LocalDate to, ZoneId zone, Long projectId) {
		requireReportRole(actor);
		DateRange range = DateRange.resolve(from, to, zone, clock, DEFAULT_DAYS);
		Instant now = Instant.now(clock);
		Map<Long, ProjectInfo> scope = analytics.scope(actor, projectId).stream()
				.collect(Collectors.toMap(ProjectInfo::id, Function.identity()));
		List<TaskRecord> records = tasks.tasksOpenDuring(scope.keySet(), range.start(), range.end(), MAX_TASK_ROWS + 1);
		if (records.size() > MAX_TASK_ROWS) {
			throw new BadRequestException("More than " + MAX_TASK_ROWS
					+ " tasks match. Choose a shorter period or a single project.");
		}
		Set<Long> people = new HashSet<>();
		records.forEach(t -> {
			people.add(t.reporterUserId());
			if (t.assigneeUserId() != null) {
				people.add(t.assigneeUserId());
			}
		});
		Map<Long, UserSummary> names = people.isEmpty() ? Map.of() : users.findByIds(people);

		Csv csv = new Csv().row("Task ID", "Project", "Title", "Status", "Priority", "Assignee", "Reporter",
				"Created", "Due", "Completed", "Overdue now");
		for (TaskRecord t : records) {
			boolean overdue = t.dueAt() != null && t.dueAt().isBefore(now) && !"DONE".equals(t.status());
			csv.row(t.id(), scope.get(t.projectId()).name(), t.title(), t.status(), t.priority(),
					t.assigneeUserId() == null ? null : name(names, t.assigneeUserId()), name(names, t.reporterUserId()),
					local(t.createdAt(), zone), local(t.dueAt(), zone), local(t.completedAt(), zone), overdue ? "yes" : "no");
		}
		return new CsvFile(filename("tasks", range.from(), range.to()), csv.bytes());
	}

	static void requireReportRole(CurrentUser actor) {
		if (!actor.hasAnyRole(Role.ADMIN, Role.PROJECT_MANAGER)) {
			throw new ForbiddenException("Reports are available to administrators and project managers.");
		}
	}

	private static String name(Map<Long, UserSummary> names, long userId) {
		UserSummary user = names.get(userId);
		return user == null ? "User " + userId : user.fullName();
	}

	private static String local(Instant instant, ZoneId zone) {
		return instant == null ? null : DATE_TIME.format(instant.atZone(zone));
	}

	private static String filename(String kind, LocalDate from, LocalDate to) {
		return "taskflow-" + kind + "_" + from + "_" + to + ".csv";
	}
}
