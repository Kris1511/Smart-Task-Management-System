package com.taskflow.dashboard.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import com.jayway.jsonpath.JsonPath;
import com.taskflow.common.security.Role;
import com.taskflow.task.web.TaskTestSupport;
import com.taskflow.testsupport.DownloadedReport;
import com.taskflow.testsupport.TestUser;

/** The Excel and PDF files: who gets them, what they cover, and that their figures are those of the dashboard. */
class ReportExportIntegrationTest extends TaskTestSupport {

	private static final List<String> KINDS = List.of("projects", "tasks", "productivity", "workload", "time", "overdue");

	private TestUser pm;
	private TestUser employee;
	private long projectId;
	/** The project manager is only a member here, so nothing about single people may appear. */
	private long memberOnlyId;
	private long invisibleId;
	private LocalDate today;

	@BeforeEach
	void seed() throws Exception {
		today = LocalDate.now(ZoneOffset.UTC);
		pm = createUser(Role.PROJECT_MANAGER);
		employee = createUser(Role.EMPLOYEE);
		TestUser otherPm = createUser(Role.PROJECT_MANAGER);
		projectId = createProject(pm, "Export A");
		addMember(pm, projectId, employee, "MEMBER");
		memberOnlyId = createProject(otherPm, "Member only");
		addMember(otherPm, memberOnlyId, pm, "MEMBER");
		invisibleId = createProject(otherPm, "Invisible");

		createTask(pm, projectId, "=1+1 is late", assignee(employee) + ",\"priority\":\"URGENT\",\"estimatedMinutes\":120" + due(-1));
		long onTime = done(createTask(pm, projectId, "Finished on time", assignee(employee) + ",\"estimatedMinutes\":60" + due(1)));
		recordTime(onTime, employee, 5400);
		done(createTask(pm, projectId, "Finished late", assignee(pm) + due(-2)));
		done(createTask(pm, projectId, "Finished by nobody", ""));
		setStatus(createTask(pm, projectId, "Stuck", ""), "BLOCKED");
		long foreign = createTask(otherPm, memberOnlyId, "Late elsewhere", assignee(otherPm) + due(-3));
		recordTime(foreign, otherPm, 7200);
		createTask(otherPm, invisibleId, "Top secret", assignee(otherPm) + due(-3));
	}

	private static String due(int days) {
		return ",\"dueAt\":\"" + Instant.now().plus(days, ChronoUnit.DAYS) + "\"";
	}

	private long done(long taskId) throws Exception {
		return setStatus(taskId, "DONE");
	}

	private long setStatus(long taskId, String status) throws Exception {
		mvc.perform(as(pm, patch("/api/tasks/" + taskId + "/status"), "{\"status\":\"" + status + "\"}")).andExpect(status().isOk());
		return taskId;
	}

	private void recordTime(long taskId, TestUser user, long seconds) {
		jdbc.update("INSERT INTO task_time_entries (task_id, user_id, started_at, ended_at, manual, created_at, updated_at)"
				+ " VALUES (?, ?, UTC_TIMESTAMP(6) - INTERVAL ? SECOND, UTC_TIMESTAMP(6), TRUE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))",
				taskId, user.getId(), seconds);
	}

	private byte[] download(TestUser user, String file, String... params) throws Exception {
		var request = get("/api/reports/" + file).param("tz", "UTC");
		for (int i = 0; i < params.length; i += 2) {
			request.param(params[i], params[i + 1]);
		}
		return mvc.perform(as(user, request)).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
	}

	/** A table without its column titles. */
	private static List<List<String>> rows(byte[] excel, String sheet) throws Exception {
		List<List<String>> rows = DownloadedReport.sheets(excel).get(sheet);
		return rows.subList(1, rows.size());
	}

	private String dashboard(TestUser user) throws Exception {
		return mvc.perform(as(user, get("/api/dashboard/summary").param("tz", "UTC"))).andReturn().getResponse().getContentAsString();
	}

	// ---- Who, and what kind of file ----

	@Test
	void everyReportIsAnExcelAndAPdfFile() throws Exception {
		for (String kind : KINDS) {
			MvcResult excel = mvc.perform(as(pm, get("/api/reports/" + kind + ".xlsx"))).andExpect(status().isOk())
					.andExpect(header().string(HttpHeaders.CONTENT_TYPE, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
					.andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
							"attachment; filename=\"taskflow-" + kind + "_" + today.minusDays(29) + "_" + today + ".xlsx\""))
					.andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store")).andReturn();
			Map<String, String> facts = DownloadedReport.facts(excel.getResponse().getContentAsByteArray());
			assertThat(facts).as(kind).containsKeys("Period", "Projects", "Created");

			MvcResult pdf = mvc.perform(as(pm, get("/api/reports/" + kind + ".pdf"))).andExpect(status().isOk())
					.andExpect(header().string(HttpHeaders.CONTENT_TYPE, "application/pdf")).andReturn();
			String text = DownloadedReport.pdfText(pdf.getResponse().getContentAsByteArray());
			assertThat(text).as(kind).contains(facts.get("Period"), "Page 1 of").doesNotContain("Top secret", "Invisible");
		}
	}

	@Test
	void onlyAdministratorsAndProjectManagers() throws Exception {
		for (String kind : KINDS) {
			mvc.perform(as(employee, get("/api/reports/" + kind + ".xlsx"))).andExpect(status().isForbidden());
			mvc.perform(as(employee, get("/api/reports/" + kind + ".pdf"))).andExpect(status().isForbidden());
			mvc.perform(get("/api/reports/" + kind + ".xlsx")).andExpect(status().isUnauthorized());
			mvc.perform(as(pm, get("/api/reports/" + kind + ".xlsx").param("projectId", "" + invisibleId))).andExpect(status().isNotFound())
					.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));
		}
		mvc.perform(as(employee, get("/api/reports/productivity"))).andExpect(status().isForbidden());
		mvc.perform(as(pm, get("/api/reports/productivity").param("projectId", "" + invisibleId))).andExpect(status().isNotFound());
	}

	@Test
	void wrongRequestsAreRefused() throws Exception {
		mvc.perform(as(pm, get("/api/reports/salaries.xlsx"))).andExpect(status().isNotFound());
		mvc.perform(as(pm, get("/api/reports/projects.docx"))).andExpect(status().isNotFound());
		mvc.perform(as(pm, get("/api/reports/projects.pdf").param("tz", "Nowhere/Land"))).andExpect(status().isBadRequest());
		mvc.perform(as(pm, get("/api/reports/projects.pdf").param("from", today.toString()).param("to", today.minusDays(1).toString())))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("from must be on or before to."));
		mvc.perform(as(pm, get("/api/reports/projects.pdf").param("from", today.minusDays(400).toString())))
				.andExpect(status().isBadRequest());
	}

	@Test
	void anUnavailableServiceIsAnErrorAndNotHalfAFile() throws Exception {
		projects.setReachable(false);
		try {
			mvc.perform(as(pm, get("/api/reports/workload.xlsx"))).andExpect(status().isServiceUnavailable())
					.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));
		} finally {
			projects.setReachable(true);
		}
	}

	// ---- The figures ----

	@Test
	void projectProgressMatchesTheDashboard() throws Exception {
		byte[] file = download(pm, "projects.xlsx");
		String dashboard = dashboard(pm);
		Map<String, String> facts = DownloadedReport.facts(file);
		assertThat(facts).containsEntry("Projects", "All projects you can see (2)")
				.containsEntry("Active projects", JsonPath.read(dashboard, "$.kpis.activeProjects").toString())
				.containsEntry("At-risk projects", JsonPath.read(dashboard, "$.kpis.atRiskProjects").toString())
				.containsEntry("Overdue tasks now", JsonPath.read(dashboard, "$.overdueTasks").toString())
				.containsEntry("Tasks completed in the period", "3");
		assertThat(facts.get("At-risk projects")).isEqualTo("2");
		List<List<String>> rows = rows(file, "Projects");
		assertThat(rows).hasSize(2);
		// name, status, dates, progress, tasks, done, open, overdue, created, completed, at risk
		assertThat(rows.get(0)).containsExactly("Export A", "Active", "", "", "0.6", "5", "3", "2", "1", "5", "3", "yes");
		assertThat(rows.get(1).get(0)).isEqualTo("Member only");
	}

	@Test
	void taskStatusMatchesTheDashboard() throws Exception {
		byte[] file = download(pm, "tasks.xlsx");
		String dashboard = dashboard(pm);
		Map<String, String> facts = DownloadedReport.facts(file);
		for (Map.Entry<String, String> status : Map.of("TODO", "To do", "IN_PROGRESS", "In progress", "IN_REVIEW", "In review",
				"BLOCKED", "Blocked", "DONE", "Done").entrySet()) {
			List<Integer> count = JsonPath.read(dashboard, "$.statusDistribution[?(@.status=='" + status.getKey() + "')].count");
			assertThat(facts).containsEntry(status.getValue() + " now", count.get(0).toString());
		}
		assertThat(facts).containsEntry("Overdue now", "2");
		assertThat(rows(file, "Status by project")).containsExactly(
				List.of("Export A", "1", "0", "0", "1", "3", "5"), List.of("Member only", "1", "0", "0", "0", "0", "1"));

		List<List<String>> tasks = rows(file, "Tasks open in the period");
		assertThat(tasks).extracting(r -> r.get(0)).containsExactly("=1+1 is late", "Finished on time", "Finished late",
				"Finished by nobody", "Stuck", "Late elsewhere");
		assertThat(tasks.get(0).subList(1, 6)).containsExactly("Export A", "To do", "Urgent", employee.getFullName(), pm.getFullName());
		assertThat(tasks.get(0).get(9)).isEqualTo("yes");
		assertThat(tasks.get(2).get(9)).as("finished late, so not overdue any more").isEqualTo("no");
		assertThat(rows(download(pm, "tasks.xlsx", "projectId", "" + memberOnlyId), "Tasks open in the period")).hasSize(1);
		assertThat(rows(download(pm, "tasks.xlsx", "from", today.minusDays(9).toString(), "to", today.minusDays(5).toString()),
				"Tasks open in the period")).isEmpty();
	}

	@Test
	void productivityCountsForTheAssigneeInManagedProjectsOnly() throws Exception {
		byte[] file = download(pm, "productivity.xlsx");
		assertThat(DownloadedReport.facts(file)).containsEntry("Projects", "All projects you manage (1)")
				.containsEntry("Tasks completed", "3").containsEntry("Of these, without an assignee", "1")
				.containsEntry("On time", "50% (1 of 2)").containsEntry("Hours recorded", "1.5");
		List<List<String>> rows = rows(file, "People");
		assertThat(rows).extracting(r -> r.get(0)).containsExactlyInAnyOrder(pm.getFullName(), employee.getFullName());
		List<String> row = rows.stream().filter(r -> r.get(0).equals(employee.getFullName())).findFirst().orElseThrow();
		// completed, on time, late, rate, average days, open, overdue, hours
		assertThat(row.subList(2, 10)).containsExactly("1", "1", "0", "1.0", "0.0", "1", "1", "1.5");

		mvc.perform(as(pm, get("/api/reports/productivity").param("tz", "UTC"))).andExpect(status().isOk())
				.andExpect(jsonPath("$.totals.completed").value(3))
				.andExpect(jsonPath("$.totals.completedUnassigned").value(1))
				.andExpect(jsonPath("$.totals.onTimeRate").value(0.5))
				.andExpect(jsonPath("$.totals.trackedSeconds").value(5400))
				.andExpect(jsonPath("$.people.length()").value(2))
				.andExpect(jsonPath("$.people[?(@.userId==" + pm.getId() + ")].late").value(1));
		mvc.perform(as(pm, get("/api/reports/productivity").param("projectId", "" + memberOnlyId)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.people.length()").value(0))
				.andExpect(jsonPath("$.totals.onTimeRate").doesNotExist());
	}

	@Test
	void timeCoversManagedProjectsAndEveryTask() throws Exception {
		byte[] file = download(pm, "time.xlsx");
		assertThat(DownloadedReport.facts(file)).containsEntry("Hours recorded in the period", "1.5");
		assertThat(rows(file, "By project")).containsExactly(List.of("Export A", "1", "1.5"));
		assertThat(rows(file, "By person")).containsExactly(List.of(employee.getFullName(), "1", "1.5"));
		assertThat(rows(file, "By task")).containsExactly(List.of("Finished on time", "Export A", "1.5", "1.5", "1.0", "0.5"));
		assertThat(rows(download(createUser(Role.ADMIN), "time.xlsx", "projectId", "" + memberOnlyId), "By project"))
				.containsExactly(List.of("Member only", "1", "2.0"));
	}

	@Test
	void workloadMatchesTheDashboard() throws Exception {
		byte[] file = download(pm, "workload.xlsx");
		assertThat(DownloadedReport.facts(file)).containsEntry("People", "3").containsEntry("Open tasks now", "3")
				.containsEntry("Of these, without an assignee", "1");
		List<List<String>> rows = rows(file, "People");
		List<String> names = JsonPath.read(dashboard(pm), "$.teamWorkload[*].fullName");
		assertThat(rows).extracting(r -> r.get(0)).containsExactlyElementsOf(names);
		List<String> row = rows.stream().filter(r -> r.get(0).equals(employee.getFullName())).findFirst().orElseThrow();
		// workload, projects, open, overdue, due in period, estimated hours, without estimate, completed
		assertThat(row.subList(2, 10)).containsExactly("High", "1", "1", "1", "1", "2.0", "0", "1");
	}

	@Test
	void overdueTasksOfThePeriodAndHowManyAreOlder() throws Exception {
		byte[] file = download(pm, "overdue.xlsx");
		assertThat(DownloadedReport.facts(file)).containsEntry("Overdue tasks now", "2").containsEntry("Of these, due in the period", "2");
		assertThat(rows(file, "Overdue tasks due in the period")).extracting(r -> r.get(0)).containsExactly("Late elsewhere", "=1+1 is late");
		assertThat(rows(file, "Overdue tasks due in the period")).extracting(r -> r.get(6)).containsExactly("3", "1");

		byte[] recent = download(pm, "overdue.xlsx", "from", today.minusDays(1).toString());
		assertThat(DownloadedReport.facts(recent)).containsEntry("Overdue tasks now", "2").containsEntry("Of these, due in the period", "1")
				.containsEntry("Of these, due before the period", "1");
		assertThat(rows(recent, "Overdue tasks due in the period")).hasSize(1);
		byte[] future = download(pm, "overdue.pdf", "from", today.plusDays(1).toString(), "to", today.plusDays(9).toString());
		assertThat(DownloadedReport.pdfText(future)).contains("Nothing to show.");
	}

	@Test
	void datesAreInTheReadersTimeZone() throws Exception {
		long taskId = createTask(pm, projectId, "Due at 20:00 UTC", ",\"dueAt\":\"" + today.minusDays(5) + "T20:00:00Z\"");
		assertThat(taskId).isPositive();
		String text = DownloadedReport.pdfText(mvc.perform(as(pm, get("/api/reports/overdue.pdf").param("tz", "Asia/Kolkata")))
				.andReturn().getResponse().getContentAsByteArray());
		assertThat(text).contains("(Asia/Kolkata)", " " + today.minusDays(4).getYear() + ", 01:30");
	}

	// ---- Long reports ----

	@Test
	void longListsAreCompleteAndTooLongOnesRefused() throws Exception {
		TestUser admin = createUser(Role.ADMIN);
		long big = createProject(pm, "Big");
		insertTasks(big, 1203);
		List<List<String>> rows = rows(download(admin, "tasks.xlsx", "projectId", "" + big), "Tasks open in the period");
		assertThat(rows).hasSize(1203);
		assertThat(rows.stream().map(r -> r.get(0)).distinct()).hasSize(1203);
		// All have the same due date, so the pages can only follow each other by ID.
		List<List<String>> overdue = rows(download(admin, "overdue.xlsx", "projectId", "" + big), "Overdue tasks due in the period");
		assertThat(overdue.stream().map(r -> r.get(0)).distinct()).hasSize(1203);

		insertTasks(big, 3800);
		mvc.perform(as(admin, get("/api/reports/tasks.pdf").param("projectId", "" + big))).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("more than 5,000 rows")));
		assertThat(rows(download(admin, "tasks.xlsx", "projectId", "" + big), "Tasks open in the period")).hasSize(5003);
	}

	private void insertTasks(long project, int count) {
		jdbc.update("INSERT INTO tasks (project_id, title, reporter_user_id, status, status_rank, priority, priority_rank, due_at,"
				+ " created_at, updated_at) SELECT ?, CONCAT('Task ', ?, '-', n), ?, 'TODO', 0, 'LOW', 0, UTC_DATE() - INTERVAL 1 DAY,"
				+ " UTC_TIMESTAMP(6), UTC_TIMESTAMP(6) FROM (WITH RECURSIVE seq (n) AS (SELECT 1 UNION ALL SELECT n + 1 FROM seq"
				+ " WHERE n < 1000) SELECT a.n + 1000 * (b.n - 1) AS n FROM seq a JOIN seq b ON b.n <= 5) numbers WHERE n <= ?",
				project, count, pm.getId(), count);
	}

	@Test
	void averagesAreThoseOfTheDashboard() throws Exception {
		jdbc.update("UPDATE tasks SET created_at = created_at - INTERVAL 3 DAY WHERE project_id = ? AND status = 'DONE'", projectId);
		String average = DownloadedReport.facts(download(pm, "productivity.xlsx", "projectId", "" + projectId)).get("Average days to complete");
		double kpi = ((Number) JsonPath.read(dashboard(pm), "$.kpis.averageCompletionDays")).doubleValue();
		assertThat(Double.parseDouble(average)).isEqualTo(kpi, within(0.001)).isEqualTo(3.0, within(0.05));
	}
}
