package com.taskflow.dashboard.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.stereotype.Service;

import com.taskflow.auth.api.UserDirectory;
import com.taskflow.auth.api.UserSummary;
import com.taskflow.common.Texts;
import com.taskflow.common.report.ReportDocument;
import com.taskflow.common.report.ReportDocument.Column;
import com.taskflow.common.report.ReportDocument.Fact;
import com.taskflow.common.report.ReportDocument.Table;
import com.taskflow.common.security.CurrentUser;
import com.taskflow.dashboard.dto.AnalyticsDtos.ProjectRow;
import com.taskflow.dashboard.dto.DashboardDtos.WorkloadRow;
import com.taskflow.dashboard.dto.ReportDtos.ProductivityReport;
import com.taskflow.dashboard.dto.ReportDtos.ProductivityTotals;
import com.taskflow.dashboard.dto.ReportDtos.TimeReport;
import com.taskflow.project.api.ProjectDirectory;
import com.taskflow.project.api.ProjectInfo;
import com.taskflow.project.api.ProjectMembership;
import com.taskflow.task.api.TaskRecord;
import com.taskflow.task.api.TaskStatistics;
import com.taskflow.task.api.TaskStatisticsSnapshot.AssigneeLoad;

/**
 * The reports to download as Excel or PDF. The figures come from the services behind the dashboard, analytics and the reports
 * page, so all of them agree. Access is the same too: administrators and project managers, for the projects they can see,
 * and for what single people did only the projects they manage.
 */
@Service
public class ReportExportService {

	/** Also the name in the address, in lower case. */
	public enum Kind {
		PROJECTS("Project summary"), TASKS("Task list"), PRODUCTIVITY("Employee productivity"), WORKLOAD("Workload"),
		TIME("Recorded time"), OVERDUE("Overdue tasks");

		private final String title;

		Kind(String title) {
			this.title = title;
		}
	}

	private static final int PAGE = 500;
	private static final List<String> STATUSES = List.of("TODO", "IN_PROGRESS", "IN_REVIEW", "BLOCKED", "DONE");
	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);
	private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.ENGLISH);

	private final AnalyticsService analytics;
	private final ProjectRows projectRows;
	private final ProductivityService productivity;
	private final TimeReportService time;
	private final ProjectDirectory projects;
	private final TaskStatistics tasks;
	private final UserDirectory users;
	private final Clock clock;

	public ReportExportService(AnalyticsService analytics, ProjectRows projectRows, ProductivityService productivity,
			TimeReportService time, ProjectDirectory projects, TaskStatistics tasks, UserDirectory users, Clock clock) {
		this.analytics = analytics;
		this.projectRows = projectRows;
		this.productivity = productivity;
		this.time = time;
		this.projects = projects;
		this.tasks = tasks;
		this.users = users;
		this.clock = clock;
	}

	/** Checks access and prepares the report. Long lists are read only while the file is written. */
	public ReportDocument document(Kind kind, CurrentUser actor, LocalDate from, LocalDate to, ZoneId zone, Long projectId) {
		ReportService.requireReportRole(actor);
		DateRange range = DateRange.resolve(from, to, zone, clock, ReportService.DEFAULT_DAYS);
		boolean managedOnly = kind == Kind.PRODUCTIVITY || kind == Kind.TIME;
		List<ProjectInfo> scope = managedOnly ? analytics.managed(actor, projectId) : analytics.scope(actor, projectId);
		Scope report = new Scope(scope, range, Instant.now(clock));

		List<Fact> facts = new ArrayList<>(List.of(
				new Fact("Period", DATE.format(range.from()) + " – " + DATE.format(range.to())),
				new Fact("Projects", projectId != null && scope.size() == 1 ? scope.get(0).name()
						: "All projects you " + (managedOnly ? "manage" : "can see") + " (" + scope.size() + ")"),
				new Fact("Created", DATE_TIME.format(report.now.atZone(zone)) + " (" + zone.getId() + ")")));
		List<Table> tables = switch (kind) {
			case PROJECTS -> projects(report, facts);
			case TASKS -> tasks(report, facts);
			case PRODUCTIVITY -> productivity(report, facts);
			case WORKLOAD -> workload(report, facts);
			case TIME -> time(report, facts);
			case OVERDUE -> overdue(report, facts);
		};
		return new ReportDocument("taskflow-" + kind.name().toLowerCase(Locale.ROOT) + "_" + range.from() + "_" + range.to(),
				kind.title, facts, tables);
	}

	/** What a report is about. */
	private record Scope(List<ProjectInfo> projects, DateRange range, Instant now) {

		List<Long> ids() {
			return projects.stream().map(ProjectInfo::id).toList();
		}

		Map<Long, String> names() {
			return projects.stream().collect(Collectors.toMap(ProjectInfo::id, ProjectInfo::name));
		}

		LocalDate today() {
			return range.localDate(now);
		}

		LocalDateTime local(Instant at) {
			return at == null ? null : LocalDateTime.ofInstant(at, range.zone());
		}
	}

	// --- Project progress -----------------------------------------------------------------

	private List<Table> projects(Scope scope, List<Fact> facts) {
		List<ProjectRow> rows = projectRows.rows(scope.projects, scope.range, scope.now);
		Map<Long, ProjectInfo> infos = scope.projects.stream().collect(Collectors.toMap(ProjectInfo::id, Function.identity()));
		LocalDate today = scope.today();
		Function<ProjectRow, Boolean> atRisk = r -> DashboardService.atRisk(infos.get(r.id()), r.overdue() > 0, today);
		facts.addAll(List.of(
				new Fact("Active projects", scope.projects.stream().filter(ProjectInfo::active).count()),
				new Fact("At-risk projects", rows.stream().filter(atRisk::apply).count()),
				new Fact("Tasks created in the period", rows.stream().mapToLong(ProjectRow::createdInPeriod).sum()),
				new Fact("Tasks completed in the period", rows.stream().mapToLong(ProjectRow::completedInPeriod).sum()),
				new Fact("Open tasks now", rows.stream().mapToLong(ProjectRow::open).sum()),
				new Fact("Overdue tasks now", rows.stream().mapToLong(ProjectRow::overdue).sum())));
		return List.of(Table.of("Projects",
				List.of(Column.text("Project", 32), Column.text("Status", 11), Column.date("Start date"), Column.date("End date"),
						Column.percent("Progress"), Column.number("Tasks"), Column.number("Done"), Column.number("Open"),
						Column.number("Overdue"), Column.number("Created in period"), Column.number("Completed in period"),
						Column.text("At risk", 10)),
				rows.stream().map(r -> new Object[] { r.name(), Texts.label(r.status()), r.startDate(), r.endDate(), r.progress(),
						r.total(), r.done(), r.open(), r.overdue(), r.createdInPeriod(), r.completedInPeriod(),
						yesNo(atRisk.apply(r)) }).toList()));
	}

	// --- Task status ----------------------------------------------------------------------

	private List<Table> tasks(Scope scope, List<Fact> facts) {
		List<Long> ids = scope.ids();
		Map<Long, Map<String, Long>> byProject = tasks.statusByProject(ids);
		for (String status : STATUSES) {
			facts.add(new Fact(Texts.label(status) + " now", byProject.values().stream()
					.mapToLong(counts -> counts.getOrDefault(status, 0L)).sum()));
		}
		facts.add(new Fact("Overdue now", tasks.countDue(ids, null, DashboardInsightsService.ANY_TIME, scope.now)));

		List<Column> statusColumns = new ArrayList<>(List.of(Column.text("Project", 40)));
		STATUSES.forEach(status -> statusColumns.add(Column.number(Texts.label(status))));
		statusColumns.add(Column.number("All tasks"));
		List<Object[]> statusRows = byName(scope.projects).map(p -> {
			Map<String, Long> counts = byProject.getOrDefault(p.id(), Map.of());
			return Stream.of(Stream.of(p.name()), STATUSES.stream().map(status -> counts.getOrDefault(status, 0L)),
					Stream.of(counts.values().stream().mapToLong(Long::longValue).sum())).flatMap(Function.identity()).toArray();
		}).toList();

		Map<Long, String> names = scope.names();
		return List.of(Table.of("Status by project", statusColumns, statusRows),
				new Table("Tasks open in the period",
						List.of(Column.text("Task", 40), Column.text("Project", 24), Column.text("Status", 12),
								Column.text("Priority", 10), Column.text("Assignee", 20), Column.text("Reporter", 20),
								Column.dateTime("Created"), Column.dateTime("Due"), Column.dateTime("Completed"),
								Column.text("Overdue now", 11)),
						tasks.countOpenDuring(ids, scope.range.start(), scope.range.end()),
						out -> writePages(after -> tasks.tasksOpenDuring(ids, scope.range.start(), scope.range.end(), after, PAGE),
								(t, people) -> out.row(t.title(), names.get(t.projectId()), Texts.label(t.status()),
										Texts.label(t.priority()), people.apply(t.assigneeUserId()), people.apply(t.reporterUserId()),
										scope.local(t.createdAt()), scope.local(t.dueAt()), scope.local(t.completedAt()),
										yesNo(isOverdue(t, scope.now))))));
	}

	static boolean isOverdue(TaskRecord task, Instant now) {
		return task.dueAt() != null && task.dueAt().isBefore(now) && !"DONE".equals(task.status());
	}

	// --- Overdue tasks --------------------------------------------------------------------

	private List<Table> overdue(Scope scope, List<Fact> facts) {
		List<Long> ids = scope.ids();
		Instant from = scope.range.start();
		Instant to = Stream.of(scope.range.end(), scope.now).min(Comparator.naturalOrder()).orElseThrow();
		long due = from.isBefore(to) ? tasks.countDue(ids, null, from, to) : 0;
		facts.addAll(List.of(
				new Fact("Overdue tasks now", tasks.countDue(ids, null, DashboardInsightsService.ANY_TIME, scope.now)),
				new Fact("Of these, due in the period", due),
				new Fact("Of these, due before the period", tasks.countDue(ids, null, DashboardInsightsService.ANY_TIME,
						from.isBefore(scope.now) ? from : scope.now))));
		Map<Long, String> names = scope.names();
		return List.of(new Table("Overdue tasks due in the period",
				List.of(Column.text("Task", 44), Column.text("Project", 26), Column.text("Assignee", 22), Column.text("Status", 12),
						Column.text("Priority", 10), Column.dateTime("Due"), Column.number("Days overdue")),
				due, out -> {
					if (due > 0) {
						writePages(after -> tasks.tasksDue(ids, null, from, to, after, PAGE),
								(t, people) -> out.row(t.title(), names.get(t.projectId()), people.apply(t.assigneeUserId()),
										Texts.label(t.status()), Texts.label(t.priority()), scope.local(t.dueAt()),
										ChronoUnit.DAYS.between(scope.range.localDate(t.dueAt()), scope.today())));
					}
				}));
	}

	// --- Workload -------------------------------------------------------------------------

	private List<Table> workload(Scope scope, List<Fact> facts) {
		List<Long> ids = scope.ids();
		Map<Long, AssigneeLoad> load = tasks.openByAssignee(ids, scope.now);
		Map<Long, Long> memberships = projects.memberships(ids).stream()
				.collect(Collectors.groupingBy(ProjectMembership::userId, Collectors.counting()));
		Set<Long> people = new HashSet<>(memberships.keySet());
		people.addAll(load.keySet());
		Map<Long, UserSummary> directory = people.isEmpty() ? Map.of() : users.findByIds(people);
		List<WorkloadRow> rows = DashboardService.everybodysWorkload(people, directory, load);
		Map<Long, Long> due = tasks.dueByAssignee(ids, scope.range.start(), scope.range.end());
		Map<Long, Long> completed = tasks.completions(ids, scope.range.start(), scope.range.end()).stream()
				.filter(c -> c.assigneeUserId() != null)
				.collect(Collectors.groupingBy(c -> c.assigneeUserId(), Collectors.counting()));

		long assigned = rows.stream().mapToLong(WorkloadRow::activeTasks).sum();
		long open = tasks.countsByProject(ids, scope.now).values().stream().mapToLong(c -> c.open()).sum();
		facts.addAll(List.of(new Fact("People", (long) rows.size()), new Fact("Open tasks now", open),
				new Fact("Of these, without an assignee", open - assigned),
				new Fact("Workload", "Overloaded: 10 open or 3 overdue tasks. High: 6 open or 1 overdue. Balanced: 2 open.")));
		return List.of(Table.of("People",
				List.of(Column.text("Person", 24), Column.text("Job title", 22), Column.text("Workload", 12),
						Column.number("Projects"), Column.number("Open tasks"), Column.number("Overdue"),
						Column.number("Open, due in period"), Column.hours("Estimated hours, open"),
						Column.number("Open without estimate"), Column.number("Completed in period")),
				rows.stream().map(r -> {
					AssigneeLoad l = load.getOrDefault(r.userId(), AssigneeLoad.NONE);
					return new Object[] { r.fullName(), r.jobTitle(), Texts.label(r.status().name()),
							memberships.getOrDefault(r.userId(), 0L), l.open(), l.overdue(), due.getOrDefault(r.userId(), 0L),
							l.estimatedMinutes() * 60, l.withoutEstimate(), completed.getOrDefault(r.userId(), 0L) };
				}).toList()));
	}

	// --- Employee productivity ------------------------------------------------------------

	private List<Table> productivity(Scope scope, List<Fact> facts) {
		ProductivityReport report = productivity.report(scope.projects, scope.range);
		ProductivityTotals totals = report.totals();
		facts.addAll(List.of(new Fact("Tasks completed", totals.completed()),
				new Fact("Of these, without an assignee", totals.completedUnassigned()),
				new Fact("On time", totals.onTimeRate() == null ? "No completed task had a due date"
						: Math.round(totals.onTimeRate() * 100) + "% (" + totals.onTime() + " of " + (totals.onTime() + totals.late()) + ")"),
				new Fact("Average days to complete", totals.averageCompletionDays()),
				new Fact("Hours recorded", totals.trackedSeconds() / 3600.0)));
		return List.of(Table.of("People",
				List.of(Column.text("Person", 24), Column.text("Job title", 22), Column.number("Completed"), Column.number("On time"),
						Column.number("Late"), Column.percent("On-time rate"), Column.decimal("Average days to complete"),
						Column.number("Open now"), Column.number("Overdue now"), Column.hours("Hours recorded")),
				report.people().stream().map(p -> new Object[] { p.fullName(), p.jobTitle(), p.completed(), p.onTime(), p.late(),
						p.onTimeRate(), p.averageCompletionDays(), p.openTasks(), p.overdueTasks(), p.trackedSeconds() }).toList()));
	}

	// --- Time tracking --------------------------------------------------------------------

	private List<Table> time(Scope scope, List<Fact> facts) {
		TimeReport report = time.report(scope.projects, scope.range, Integer.MAX_VALUE);
		facts.add(new Fact("Hours recorded in the period", report.trackedSeconds() / 3600.0));
		return List.of(
				Table.of("By project", List.of(Column.text("Project", 40), Column.number("People"), Column.hours("Hours")),
						report.projects().stream().map(p -> new Object[] { p.name(), p.people(), p.trackedSeconds() }).toList()),
				Table.of("By person", List.of(Column.text("Person", 40), Column.number("Tasks"), Column.hours("Hours")),
						report.people().stream().map(p -> new Object[] { p.fullName(), p.tasks(), p.trackedSeconds() }).toList()),
				Table.of("By task",
						List.of(Column.text("Task", 44), Column.text("Project", 28), Column.hours("Hours in period"),
								Column.hours("Hours in total"), Column.hours("Estimated hours"), Column.hours("Over estimate")),
						report.tasks().stream().map(t -> {
							Long estimate = t.estimatedMinutes() == null ? null : t.estimatedMinutes() * 60L;
							return new Object[] { t.title(), t.projectName(), t.trackedSeconds(), t.totalSeconds(), estimate,
									estimate == null ? null : Math.max(0, t.totalSeconds() - estimate) };
						}).toList()));
	}

	// --------------------------------------------------------------------------------------

	private interface TaskWriter {
		/** @param people the name for a user ID; null for null */
		void write(TaskRecord task, Function<Long, String> people);
	}

	/** Reads page after page until there is nothing left; names are asked for once per person. */
	private void writePages(Pages pages, TaskWriter writer) {
		Map<Long, String> names = new HashMap<>();
		Function<Long, String> people = id -> id == null ? null : names.getOrDefault(id, "User " + id);
		List<TaskRecord> page = pages.after(null);
		while (!page.isEmpty()) {
			Set<Long> unknown = page.stream().flatMap(t -> Stream.of(t.assigneeUserId(), t.reporterUserId()))
					.filter(Objects::nonNull).filter(id -> !names.containsKey(id)).collect(Collectors.toSet());
			if (!unknown.isEmpty()) {
				users.findByIds(unknown).values().forEach(u -> names.put(u.id(), u.fullName()));
			}
			page.forEach(task -> writer.write(task, people));
			page = page.size() < PAGE ? List.of() : pages.after(page.get(page.size() - 1));
		}
	}

	private interface Pages {
		/** @param last the last task of the page before, or null */
		List<TaskRecord> after(TaskRecord last);
	}

	private static Stream<ProjectInfo> byName(List<ProjectInfo> projects) {
		return projects.stream().sorted(Comparator.comparing(ProjectInfo::name, String.CASE_INSENSITIVE_ORDER)
				.thenComparingLong(ProjectInfo::id));
	}

	private static String yesNo(boolean value) {
		return value ? "yes" : "no";
	}
}
