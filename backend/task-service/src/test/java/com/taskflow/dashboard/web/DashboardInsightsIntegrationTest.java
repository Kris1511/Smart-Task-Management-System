package com.taskflow.dashboard.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.TemporalAdjusters;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.jayway.jsonpath.JsonPath;
import com.taskflow.common.security.Role;
import com.taskflow.task.web.TaskTestSupport;
import com.taskflow.testsupport.TestUser;

/** The lists and trends of the dashboard, against real rows. */
class DashboardInsightsIntegrationTest extends TaskTestSupport {

	private static final ZoneId KIRITIMATI = ZoneId.of("Pacific/Kiritimati");

	private TestUser pm;
	private TestUser employee;
	private long projectId;
	private long endedId;
	private LocalDate today;

	@BeforeEach
	void seed() throws Exception {
		today = LocalDate.now(ZoneOffset.UTC);
		pm = createUser(Role.PROJECT_MANAGER);
		employee = createUser(Role.EMPLOYEE);
		projectId = createProject(pm, "Insights A");
		addMember(pm, projectId, employee, "MEMBER");
		endedId = projects.create(pm.getId(), "Ended", "ACTIVE", null, today.minusDays(3));
		projects.create(pm.getId(), "Healthy", "ACTIVE", null, today.plusDays(3));
		projects.create(pm.getId(), "Ended but on hold", "ON_HOLD", null, today.minusDays(3));

		createTask(pm, projectId, "Late", assignee(employee) + due(today.minusDays(2)));
		createTask(pm, projectId, "Today", assignee(employee) + due(today));
		createTask(pm, projectId, "Manager's own", assignee(pm) + due(today));
		createTask(pm, projectId, "In six days", due(today.plusDays(6)));
		createTask(pm, projectId, "In seven days", due(today.plusDays(7)));
		setStatus(createTask(pm, projectId, "Stuck", ""), "BLOCKED");
		setStatus(createTask(pm, projectId, "Finished today", assignee(employee) + due(today)), "DONE");
		long other = createProject(createUser(Role.PROJECT_MANAGER), "Somebody else's");
		jdbc.update("INSERT INTO tasks (project_id, title, reporter_user_id, assignee_user_id, status, status_rank, priority, priority_rank,"
				+ " due_at, created_at, updated_at) VALUES (?, 'Not in sight', ?, ?, 'TODO', 0, 'LOW', 0, UTC_TIMESTAMP(6) - INTERVAL 1 DAY,"
				+ " UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))", other, employee.getId(), employee.getId());
	}

	/** Due at the end of the day, as the web app sends it. */
	private static String due(LocalDate day) {
		return ",\"dueAt\":\"" + day + "T23:59:59Z\"";
	}

	private void setStatus(long taskId, String status) throws Exception {
		mvc.perform(as(pm, patch("/api/tasks/" + taskId + "/status"), "{\"status\":\"" + status + "\"}")).andExpect(status().isOk());
	}

	private String body(TestUser user, String path) throws Exception {
		return mvc.perform(as(user, get(path).param("tz", "UTC"))).andExpect(status().isOk()).andReturn().getResponse()
				.getContentAsString();
	}

	@Test
	void whatNeedsAttention() throws Exception {
		mvc.perform(as(employee, get("/api/dashboard/insights").param("tz", "UTC"))).andExpect(status().isOk())
				.andExpect(jsonPath("$.myTasks.total").value(2))
				.andExpect(jsonPath("$.myTasks.overdue").value(1))
				.andExpect(jsonPath("$.myTasks.tasks[*].title").value(contains("Late", "Today")))
				.andExpect(jsonPath("$.myTasks.tasks[*].overdue").value(contains(true, false)))
				.andExpect(jsonPath("$.overdue.total").value(1))
				.andExpect(jsonPath("$.overdue.tasks[0].title").value("Late"))
				.andExpect(jsonPath("$.overdue.tasks[0].projectName").value("Insights A"))
				.andExpect(jsonPath("$.overdue.tasks[0].assigneeName").value(employee.getFullName()))
				.andExpect(jsonPath("$.upcoming.total").value(3))
				.andExpect(jsonPath("$.upcoming.overdue").value(0))
				.andExpect(jsonPath("$.upcoming.tasks[*].title").value(contains("Today", "Manager's own", "In six days")));
		mvc.perform(as(pm, get("/api/dashboard/insights").param("tz", "UTC")))
				.andExpect(jsonPath("$.myTasks.tasks[*].title").value(contains("Manager's own")));
		mvc.perform(get("/api/dashboard/insights")).andExpect(status().isUnauthorized());
		mvc.perform(as(pm, get("/api/dashboard/insights").param("tz", "Nowhere/Land"))).andExpect(status().isBadRequest());
	}

	@Test
	void listsAreShortButTheTotalIsNot() throws Exception {
		for (int i = 1; i <= 6; i++) {
			createTask(pm, projectId, "Older " + i, due(today.minusDays(10 + i)));
		}
		mvc.perform(as(pm, get("/api/dashboard/insights").param("tz", "UTC")))
				.andExpect(jsonPath("$.overdue.total").value(7))
				.andExpect(jsonPath("$.overdue.tasks[*].title").value(contains("Older 6", "Older 5", "Older 4", "Older 3", "Older 2")))
				.andExpect(jsonPath("$.overdue.tasks[0].assigneeName").doesNotExist());
	}

	/** The same rules as the summary, so the two cannot disagree. */
	@Test
	void figuresAgreeWithTheSummary() throws Exception {
		String summary = body(pm, "/api/dashboard/summary");
		String insights = body(pm, "/api/dashboard/insights");
		assertThat((Object) JsonPath.read(insights, "$.risks.total")).isEqualTo(2).isEqualTo(JsonPath.read(summary, "$.kpis.atRiskProjects"));
		assertThat((Object) JsonPath.read(insights, "$.overdue.total")).isEqualTo(JsonPath.read(summary, "$.overdueTasks"));
		List<String> workload = JsonPath.read(summary, "$.teamWorkload[*].status");
		for (String status : List.of("LIGHT", "BALANCED", "HIGH", "OVERLOADED")) {
			List<Integer> people = JsonPath.read(insights, "$.workload[?(@.status=='" + status + "')].people");
			assertThat(people).as(status).containsExactly((int) workload.stream().filter(status::equals).count());
		}
	}

	@Test
	void projectsAtRiskSayWhy() throws Exception {
		mvc.perform(as(pm, get("/api/dashboard/insights").param("tz", "UTC")))
				.andExpect(jsonPath("$.risks.projects[*].name").value(contains("Insights A", "Ended")))
				.andExpect(jsonPath("$.risks.projects[0].overdueTasks").value(1))
				.andExpect(jsonPath("$.risks.projects[0].endDatePassed").value(false))
				.andExpect(jsonPath("$.risks.projects[0].blockedTasks").value(1))
				.andExpect(jsonPath("$.risks.projects[0].openTasks").value(6))
				.andExpect(jsonPath("$.risks.projects[0].progress").value(0.143))
				.andExpect(jsonPath("$.risks.projects[1].id").value(endedId))
				.andExpect(jsonPath("$.risks.projects[1].endDatePassed").value(true))
				.andExpect(jsonPath("$.risks.projects[1].progress").doesNotExist());
	}

	@Test
	void weeksAndMonths() throws Exception {
		LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
		jdbc.update("UPDATE tasks SET completed_at = ?, created_at = ? WHERE project_id = ? AND status = 'DONE'",
				monday.minusDays(1) + " 23:59:59", monday.minusWeeks(7) + " 00:00:00", projectId);
		mvc.perform(as(pm, get("/api/dashboard/insights").param("tz", "UTC")))
				.andExpect(jsonPath("$.weeks.length()").value(8))
				.andExpect(jsonPath("$.weeks[0].start").value(monday.minusWeeks(7).toString()))
				.andExpect(jsonPath("$.weeks[0].created").value(1))
				.andExpect(jsonPath("$.weeks[6].end").value(monday.minusDays(1).toString()))
				.andExpect(jsonPath("$.weeks[6].completed").value(1))
				.andExpect(jsonPath("$.weeks[7].start").value(monday.toString()))
				.andExpect(jsonPath("$.weeks[7].end").value(today.toString()))
				.andExpect(jsonPath("$.weeks[7].created").value(6))
				.andExpect(jsonPath("$.weeks[7].completed").value(0))
				.andExpect(jsonPath("$.months.length()").value(6))
				.andExpect(jsonPath("$.months[0].start").value(today.withDayOfMonth(1).minusMonths(5).toString()))
				.andExpect(jsonPath("$.months[5].start").value(today.withDayOfMonth(1).toString()));
	}

	@Test
	void estimatedAgainstRecordedTime() throws Exception {
		long compared = createTask(pm, projectId, "Compared", assignee(employee) + ",\"estimatedMinutes\":60");
		long noTime = createTask(pm, projectId, "No time recorded", assignee(employee) + ",\"estimatedMinutes\":600");
		long open = createTask(pm, projectId, "Still open", assignee(employee) + ",\"estimatedMinutes\":30");
		for (long task : new long[] { compared, open }) {
			jdbc.update("INSERT INTO task_time_entries (task_id, user_id, started_at, ended_at, manual, created_at, updated_at) VALUES"
					+ " (?, ?, UTC_TIMESTAMP(6) - INTERVAL 2 HOUR, UTC_TIMESTAMP(6), TRUE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))", task,
					employee.getId());
		}
		setStatus(compared, "DONE");
		setStatus(noTime, "DONE");
		mvc.perform(as(pm, get("/api/dashboard/insights").param("tz", "UTC")))
				.andExpect(jsonPath("$.effort.total.tasks").value(1))
				.andExpect(jsonPath("$.effort.total.estimatedMinutes").value(60))
				.andExpect(jsonPath("$.effort.total.trackedSeconds").value(7200))
				// "Finished today" has no estimate, the other no time.
				.andExpect(jsonPath("$.effort.total.tasksLeftOut").value(2))
				.andExpect(jsonPath("$.effort.projects.length()").value(1))
				.andExpect(jsonPath("$.effort.projects[0].name").value("Insights A"));
	}

	@Test
	void somebodyWithoutProjects() throws Exception {
		mvc.perform(as(createUser(Role.EMPLOYEE), get("/api/dashboard/insights"))).andExpect(status().isOk())
				.andExpect(jsonPath("$.myTasks.total").value(0))
				.andExpect(jsonPath("$.risks.total").value(0))
				.andExpect(jsonPath("$.weeks.length()").value(8))
				.andExpect(jsonPath("$.workload[*].people").value(contains(0, 0, 0, 0)))
				.andExpect(jsonPath("$.effort.total.tasks").value(0));
	}

	/** "Today" ends at the reader's midnight. */
	@Test
	void todayIsTheReadersDay() throws Exception {
		TestUser person = createUser(Role.EMPLOYEE);
		long project = createProject(pm, "Time zones");
		addMember(pm, project, person, "MEMBER");
		// Kiritimati is 14 hours ahead of UTC, Pago Pago 11 behind: 25 hours apart, so never on the same day.
		Instant endOfDayInKiritimati = LocalDate.now(KIRITIMATI).plusDays(1)
				.atStartOfDay(KIRITIMATI).toInstant();
		createTask(pm, project, "Just after midnight", assignee(person) + ",\"dueAt\":\"" + endOfDayInKiritimati.plusSeconds(60) + "\"");
		mvc.perform(as(person, get("/api/dashboard/insights").param("tz", "Pacific/Kiritimati"))).andExpect(jsonPath("$.myTasks.total").value(0));
		mvc.perform(as(person, get("/api/dashboard/insights").param("tz", "Pacific/Pago_Pago"))).andExpect(jsonPath("$.myTasks.total").value(1));
	}
}
