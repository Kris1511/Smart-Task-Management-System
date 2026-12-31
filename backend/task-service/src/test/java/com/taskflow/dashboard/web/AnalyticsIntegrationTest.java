package com.taskflow.dashboard.web;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.taskflow.common.security.Role;
import com.taskflow.task.web.TaskTestSupport;
import com.taskflow.testsupport.TestUser;

/** Analytics figures equal what is stored, scoped to the caller's projects. */
class AnalyticsIntegrationTest extends TaskTestSupport {

	private TestUser pm;
	private TestUser employee;
	private long projectId;
	private long otherProjectId;
	private LocalDate today;

	@BeforeEach
	void seed() throws Exception {
		today = LocalDate.now(ZoneOffset.UTC);
		pm = createUser(Role.PROJECT_MANAGER);
		employee = createUser(Role.EMPLOYEE);
		projectId = createProject(pm, "Analytics A");
		addMember(pm, projectId, employee, "MEMBER");
		otherProjectId = createProject(createUser(Role.PROJECT_MANAGER), "Analytics B");

		String past = Instant.now().minus(1, ChronoUnit.DAYS).toString();
		long late = createTask(pm, projectId, "Late", assignee(employee) + ",\"priority\":\"URGENT\",\"dueAt\":\"" + past + "\"");
		createTask(pm, projectId, "Open", ",\"priority\":\"LOW\"");
		long done = createTask(pm, projectId, "Done", "");
		mvc.perform(as(pm, patch("/api/tasks/" + done + "/status"), "{\"status\":\"DONE\"}")).andExpect(status().isOk());
		// "Late" was created three days ago.
		jdbc.update("UPDATE tasks SET created_at = created_at - INTERVAL 3 DAY WHERE id = ?", late);
	}

	@Test
	void figuresMatchStoredTasks() throws Exception {
		mvc.perform(as(pm, get("/api/analytics").param("tz", "UTC")
				.param("from", today.minusDays(6).toString()).param("to", today.toString())))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.granularity").value("DAY"))
				.andExpect(jsonPath("$.trend.length()").value(7))
				.andExpect(jsonPath("$.trend[3].start").value(today.minusDays(3).toString()))
				.andExpect(jsonPath("$.trend[3].created").value(1))
				.andExpect(jsonPath("$.trend[6].created").value(2))
				.andExpect(jsonPath("$.trend[6].completed").value(1))
				.andExpect(jsonPath("$.totals.created").value(3))
				.andExpect(jsonPath("$.totals.completed").value(1))
				.andExpect(jsonPath("$.totals.open").value(2))
				.andExpect(jsonPath("$.totals.overdue").value(1))
				.andExpect(jsonPath("$.priorityDistribution[*].count").value(contains(1, 0, 0, 1)))
				.andExpect(jsonPath("$.statusDistribution[*].count").value(contains(2, 0, 0, 1, 0)))
				.andExpect(jsonPath("$.projects.length()").value(1))
				.andExpect(jsonPath("$.projects[0].name").value("Analytics A"))
				.andExpect(jsonPath("$.projects[0].total").value(3))
				.andExpect(jsonPath("$.projects[0].done").value(1))
				.andExpect(jsonPath("$.projects[0].overdue").value(1))
				.andExpect(jsonPath("$.projects[0].progress").value(0.333))
				.andExpect(jsonPath("$.workload[0].userId").value(employee.getId()))
				.andExpect(jsonPath("$.workload[0].overdueTasks").value(1));

		// A period that ends before "Late" was created counts nothing in it.
		mvc.perform(as(pm, get("/api/analytics").param("tz", "UTC")
				.param("from", today.minusDays(20).toString()).param("to", today.minusDays(10).toString())))
				.andExpect(jsonPath("$.totals.created").value(0))
				.andExpect(jsonPath("$.projects[0].createdInPeriod").value(0))
				.andExpect(jsonPath("$.projects[0].total").value(3));
	}

	@Test
	void performanceOfThePeriodAndTheOneBefore() throws Exception {
		mvc.perform(as(pm, get("/api/analytics").param("tz", "UTC")
				.param("from", today.minusDays(1).toString()).param("to", today.toString())))
				.andExpect(jsonPath("$.totals.created").value(2))
				// "Late" was created three days ago, which is in the two days before.
				.andExpect(jsonPath("$.performance.createdBefore").value(1))
				.andExpect(jsonPath("$.performance.completedBefore").value(0))
				.andExpect(jsonPath("$.performance.averageCompletionDays").value(0.0))
				.andExpect(jsonPath("$.performance.onTimeRate").doesNotExist())
				.andExpect(jsonPath("$.performance.effort.tasks").value(0))
				.andExpect(jsonPath("$.performance.effort.tasksLeftOut").value(1));
		jdbc.update("UPDATE tasks SET due_at = completed_at - INTERVAL 1 HOUR WHERE project_id = ? AND title = 'Done'", projectId);
		mvc.perform(as(pm, get("/api/analytics").param("tz", "UTC")))
				.andExpect(jsonPath("$.performance.late").value(1))
				.andExpect(jsonPath("$.performance.onTimeRate").value(0.0));
	}

	@Test
	void longPeriodsUseWeeklyPoints() throws Exception {
		mvc.perform(as(pm, get("/api/analytics").param("from", today.minusDays(99).toString()).param("to", today.toString())))
				.andExpect(jsonPath("$.granularity").value("WEEK"))
				.andExpect(jsonPath("$.trend.length()").value(15))
				.andExpect(jsonPath("$.trend[14].end").value(today.toString()));
	}

	@Test
	void defaultsToTheLast30Days() throws Exception {
		mvc.perform(as(pm, get("/api/analytics").param("tz", "UTC")))
				.andExpect(jsonPath("$.from").value(today.minusDays(29).toString()))
				.andExpect(jsonPath("$.to").value(today.toString()))
				.andExpect(jsonPath("$.trend.length()").value(30));
	}

	@Test
	void scopeAndValidation() throws Exception {
		mvc.perform(as(pm, get("/api/analytics").param("projectId", String.valueOf(otherProjectId))))
				.andExpect(status().isNotFound());
		mvc.perform(as(employee, get("/api/analytics").param("projectId", String.valueOf(projectId))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.projects[0].id").value(projectId));
		mvc.perform(as(createUser(Role.EMPLOYEE), get("/api/analytics")))
				.andExpect(jsonPath("$.projects.length()").value(0))
				.andExpect(jsonPath("$.totals.created").value(0));
		mvc.perform(as(pm, get("/api/analytics").param("from", today.toString()).param("to", today.minusDays(1).toString())))
				.andExpect(status().isBadRequest());
		mvc.perform(as(pm, get("/api/analytics").param("from", today.minusDays(400).toString()).param("to", today.toString())))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("The period can be at most 366 days."));
		mvc.perform(as(pm, get("/api/analytics").param("from", "18/12/2026"))).andExpect(status().isBadRequest());
		mvc.perform(get("/api/analytics")).andExpect(status().isUnauthorized());
	}
}
