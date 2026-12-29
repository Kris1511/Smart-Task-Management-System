package com.taskflow.dashboard.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import com.jayway.jsonpath.JsonPath;
import com.taskflow.common.security.Role;
import com.taskflow.task.web.TaskTestSupport;
import com.taskflow.testsupport.TestUser;

/** FR-07: dashboard numbers equal what is stored, and are scoped to the caller's projects. */
class DashboardIntegrationTest extends TaskTestSupport {

	private TestUser pm;
	private TestUser employee;
	private long projectId;
	private List<Long> taskIds;

	@BeforeEach
	void seed() throws Exception {
		pm = createUser(Role.PROJECT_MANAGER);
		employee = createUser(Role.EMPLOYEE);
		projectId = createProject(pm, "Dashboard A");
		addMember(pm, projectId, employee, "MEMBER");

		String past = Instant.now().minus(2, ChronoUnit.DAYS).toString();
		long overdue = createTask(pm, projectId, "Overdue", assignee(employee) + ",\"priority\":\"HIGH\",\"dueAt\":\"" + past + "\"");
		long inProgress = createTask(pm, projectId, "Working", assignee(employee) + ",\"priority\":\"URGENT\"");
		long done = createTask(pm, projectId, "Finished", ",\"priority\":\"LOW\"");
		long blocked = createTask(pm, projectId, "Stuck", ",\"priority\":\"MEDIUM\"");
		changeStatus(pm, inProgress, "IN_PROGRESS");
		changeStatus(pm, done, "DONE");
		changeStatus(pm, blocked, "BLOCKED");
		// Completed exactly two days after it was created.
		jdbc.update("UPDATE tasks SET created_at = completed_at - INTERVAL 2 DAY WHERE id = ?", done);
		taskIds = List.of(overdue, inProgress, done, blocked);

		// A project on hold is visible but not "active"; an archived one is left out entirely.
		mvc.perform(as(pm, post("/api/projects"),
				"{\"name\":\"Dashboard on hold\",\"status\":\"ON_HOLD\"}")).andExpect(status().isCreated());
		long archived = createProject(pm, "Dashboard archived");
		createTask(pm, archived, "Hidden overdue", ",\"dueAt\":\"" + past + "\"");
		mvc.perform(as(pm, delete("/api/projects/" + archived))).andExpect(status().is2xxSuccessful());
	}

	private void changeStatus(TestUser user, long taskId, String newStatus) throws Exception {
		mvc.perform(as(user, patch("/api/tasks/" + taskId + "/status"), "{\"status\":\"" + newStatus + "\"}"))
				.andExpect(status().isOk());
	}

	private long storedActivity() {
		String ids = String.join(",", taskIds.stream().map(String::valueOf).toList());
		Long history = jdbc.queryForObject("SELECT COUNT(*) FROM task_history WHERE task_id IN (" + ids + ")", Long.class);
		Long comments = jdbc.queryForObject("SELECT COUNT(*) FROM task_comments WHERE task_id IN (" + ids + ")", Long.class);
		return history + comments;
	}

	@Test
	void managerSeesNumbersMatchingStoredTasks() throws Exception {
		MvcResult result = mvc.perform(as(pm, get("/api/dashboard/summary").param("tz", "Asia/Kolkata")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.timeZone").value("Asia/Kolkata"))
				.andExpect(jsonPath("$.kpis.activeProjects").value(1))
				.andExpect(jsonPath("$.kpis.atRiskProjects").value(1))
				.andExpect(jsonPath("$.kpis.averageCompletionDays").value(2.0))
				// Two active members (owner + employee); only the employee has open tasks.
				.andExpect(jsonPath("$.kpis.utilizationRate").value(0.5))
				.andExpect(jsonPath("$.overdueTasks").value(1))
				.andExpect(jsonPath("$.statusDistribution[*].status").value(
						contains("TODO", "IN_PROGRESS", "IN_REVIEW", "DONE", "BLOCKED")))
				.andExpect(jsonPath("$.statusDistribution[*].count").value(contains(1, 1, 0, 1, 1)))
				.andExpect(jsonPath("$.priorityDistribution[*].priority").value(
						contains("LOW", "MEDIUM", "HIGH", "URGENT")))
				// Open tasks only: the DONE (LOW) task is not counted.
				.andExpect(jsonPath("$.priorityDistribution[*].count").value(contains(0, 1, 1, 1)))
				.andExpect(jsonPath("$.teamWorkload.length()").value(2))
				.andExpect(jsonPath("$.teamWorkload[0].userId").value(employee.getId()))
				.andExpect(jsonPath("$.teamWorkload[0].activeTasks").value(2))
				.andExpect(jsonPath("$.teamWorkload[0].overdueTasks").value(1))
				.andExpect(jsonPath("$.teamWorkload[0].status").value("HIGH"))
				.andExpect(jsonPath("$.teamWorkload[0].active").value(true))
				.andExpect(jsonPath("$.teamWorkload[1].userId").value(pm.getId()))
				.andExpect(jsonPath("$.teamWorkload[1].status").value("LIGHT"))
				.andExpect(jsonPath("$.teamActivity.changeVsPreviousPeriod").doesNotExist())
				.andReturn();

		String body = result.getResponse().getContentAsString();
		long total = ((Number) JsonPath.read(body, "$.teamActivity.totalEvents")).longValue();
		List<Integer> cellCounts = JsonPath.read(body, "$.teamActivity.cells[*].count");
		assertThat(total).isEqualTo(storedActivity()).isPositive();
		assertThat(cellCounts.stream().mapToLong(Integer::longValue).sum()).isEqualTo(total);
	}

	@Test
	void memberSeesTheSameProjectNumbers() throws Exception {
		mvc.perform(as(employee, get("/api/dashboard/summary")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.timeZone").value("UTC"))
				.andExpect(jsonPath("$.kpis.activeProjects").value(1))
				.andExpect(jsonPath("$.overdueTasks").value(1))
				.andExpect(jsonPath("$.statusDistribution[*].count").value(contains(1, 1, 0, 1, 1)));
	}

	@Test
	void outsiderSeesNothingFromOtherProjects() throws Exception {
		TestUser outsider = createUser(Role.EMPLOYEE);
		mvc.perform(as(outsider, get("/api/dashboard/summary")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.kpis.activeProjects").value(0))
				.andExpect(jsonPath("$.kpis.atRiskProjects").value(0))
				.andExpect(jsonPath("$.kpis.utilizationRate").doesNotExist())
				.andExpect(jsonPath("$.kpis.averageCompletionDays").doesNotExist())
				.andExpect(jsonPath("$.overdueTasks").value(0))
				.andExpect(jsonPath("$.statusDistribution[*].count").value(contains(0, 0, 0, 0, 0)))
				.andExpect(jsonPath("$.teamActivity.totalEvents").value(0))
				.andExpect(jsonPath("$.teamWorkload.length()").value(0));
	}

	@Test
	void numbersFollowWrites() throws Exception {
		long open = createTask(pm, projectId, "Another", assignee(employee));
		changeStatus(employee, open, "IN_REVIEW");
		mvc.perform(as(pm, get("/api/dashboard/summary")))
				.andExpect(jsonPath("$.statusDistribution[2].status").value("IN_REVIEW"))
				.andExpect(jsonPath("$.statusDistribution[2].count").value(1))
				.andExpect(jsonPath("$.teamWorkload[0].activeTasks").value(3));
	}

	@Test
	void rejectsUnknownTimeZone() throws Exception {
		mvc.perform(as(pm, get("/api/dashboard/summary").param("tz", "Mars/Olympus")))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("tz must be an IANA time zone such as Europe/London."));
	}

	@Test
	void requiresAuthentication() throws Exception {
		mvc.perform(get("/api/dashboard/summary")).andExpect(status().isUnauthorized());
	}
}
