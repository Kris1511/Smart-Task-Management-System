package com.taskflow.dashboard.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneOffset;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MvcResult;

import com.taskflow.common.security.Role;
import com.taskflow.task.web.TaskTestSupport;
import com.taskflow.testsupport.TestUser;

/** Reports: ADMIN/PM only, scoped to their projects, with safe CSV downloads. */
class ReportIntegrationTest extends TaskTestSupport {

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
		projectId = createProject(pm, "Report A");
		addMember(pm, projectId, employee, "MEMBER");
		otherProjectId = createProject(createUser(Role.PROJECT_MANAGER), "Report B");

		createTask(pm, projectId, "=HYPERLINK(\\\"http://evil.test\\\")", assignee(employee));
		createTask(pm, projectId, "Fix login, then logout", "");
		long old = createTask(pm, projectId, "Finished long ago", "");
		mvc.perform(as(pm, patch("/api/tasks/" + old + "/status"), "{\"status\":\"DONE\"}")).andExpect(status().isOk());
		jdbc.update("UPDATE tasks SET created_at = created_at - INTERVAL 90 DAY, completed_at = completed_at - INTERVAL 60 DAY"
				+ " WHERE id = ?", old);
	}

	private String csv(MvcResult result) {
		return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
	}

	@Test
	void employeesCannotUseReports() throws Exception {
		for (String path : new String[] { "/api/reports/projects", "/api/reports/projects.csv", "/api/reports/tasks.csv" }) {
			mvc.perform(as(employee, get(path))).andExpect(status().isForbidden());
		}
		mvc.perform(get("/api/reports/projects")).andExpect(status().isUnauthorized());
	}

	@Test
	void projectSummaryForThePeriod() throws Exception {
		mvc.perform(as(pm, get("/api/reports/projects").param("tz", "UTC")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.from").value(today.minusDays(29).toString()))
				.andExpect(jsonPath("$.projects.length()").value(1))
				.andExpect(jsonPath("$.projects[0].name").value("Report A"))
				.andExpect(jsonPath("$.projects[0].createdInPeriod").value(2))
				.andExpect(jsonPath("$.projects[0].completedInPeriod").value(0))
				.andExpect(jsonPath("$.projects[0].total").value(3))
				.andExpect(jsonPath("$.totals.open").value(2));
		mvc.perform(as(pm, get("/api/reports/projects").param("projectId", String.valueOf(otherProjectId))))
				.andExpect(status().isNotFound());
	}

	@Test
	void taskCsvIsAttachmentScopedAndSafe() throws Exception {
		MvcResult result = mvc.perform(as(pm, get("/api/reports/tasks.csv").param("tz", "UTC")))
				.andExpect(status().isOk())
				.andExpect(header().string(HttpHeaders.CONTENT_TYPE, "text/csv;charset=UTF-8"))
				.andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
						"attachment; filename=\"taskflow-tasks_" + today.minusDays(29) + "_" + today + ".csv\""))
				.andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
				.andReturn();
		String body = csv(result);
		assertThat(body).startsWith("\uFEFFTask ID,Project,Title,Status,Priority,Assignee,Reporter,Created,Due,Completed,Overdue now\r\n");
		// A formula-looking title is neutralised and quoted (it contains quotes); a comma forces quoting.
		assertThat(body).contains(",\"'=HYPERLINK(\"\"http://evil.test\"\")\",");
		assertThat(body).contains(",\"Fix login, then logout\",");
		assertThat(body).contains("Report A").doesNotContain("Report B");
		// Completed before the period: not part of it.
		assertThat(body).doesNotContain("Finished long ago");
		assertThat(body.split("\r\n")).hasSize(3);
	}

	@Test
	void taskCsvCoversTasksStillOpenFromEarlier() throws Exception {
		MvcResult result = mvc.perform(as(pm, get("/api/reports/tasks.csv")
				.param("from", today.minusDays(100).toString()).param("to", today.minusDays(65).toString())))
				.andExpect(status().isOk()).andReturn();
		assertThat(csv(result)).contains("Finished long ago");
	}

	@Test
	void projectCsv() throws Exception {
		MvcResult result = mvc.perform(as(pm, get("/api/reports/projects.csv").param("tz", "UTC")))
				.andExpect(status().isOk())
				.andReturn();
		String[] lines = csv(result).split("\r\n");
		assertThat(lines[0]).isEqualTo("\uFEFFProject ID,Project,Status,Start date,End date,Created in period,"
				+ "Completed in period,Total tasks,Done,Open,Overdue,Progress %");
		assertThat(lines[1]).isEqualTo(projectId + ",Report A,ACTIVE,,,2,0,3,1,2,0,33");
	}

	@Test
	void adminSeesEveryProject() throws Exception {
		mvc.perform(as(createUser(Role.ADMIN), get("/api/reports/projects").param("projectId", String.valueOf(otherProjectId))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.projects[0].name").value("Report B"));
	}
}
