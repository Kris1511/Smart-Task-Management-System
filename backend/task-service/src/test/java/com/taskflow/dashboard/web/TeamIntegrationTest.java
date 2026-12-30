package com.taskflow.dashboard.web;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.taskflow.common.security.Role;
import com.taskflow.task.web.TaskTestSupport;
import com.taskflow.testsupport.TestUser;

/** Team members: people in the caller's projects, with workload; nobody from projects they cannot see. */
class TeamIntegrationTest extends TaskTestSupport {

	private TestUser pm;
	private TestUser employee;
	private TestUser otherPm;
	private TestUser stranger;
	private long projectId;
	private long otherProjectId;

	@BeforeEach
	void seed() throws Exception {
		pm = createUser(Role.PROJECT_MANAGER);
		employee = createUser(Role.EMPLOYEE);
		otherPm = createUser(Role.PROJECT_MANAGER);
		stranger = createUser(Role.EMPLOYEE);
		projectId = createProject(pm, "Team A");
		addMember(pm, projectId, employee, "MEMBER");
		otherProjectId = createProject(otherPm, "Team B");
		addMember(otherPm, otherProjectId, stranger, "MEMBER");

		String past = Instant.now().minus(1, ChronoUnit.DAYS).toString();
		createTask(pm, projectId, "Late", assignee(employee) + ",\"dueAt\":\"" + past + "\"");
		createTask(pm, projectId, "Open", assignee(employee));
		// Work in a project the PM cannot see is not counted.
		createTask(otherPm, otherProjectId, "Elsewhere", "");
	}

	@Test
	void managerSeesTheirProjectMembersWithWorkload() throws Exception {
		mvc.perform(as(pm, get("/api/team").param("sort", "openTasks,desc")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(2))
				.andExpect(jsonPath("$.content[*].userId").value(contains(employee.getId().intValue(), pm.getId().intValue())))
				.andExpect(jsonPath("$.content[0].openTasks").value(2))
				.andExpect(jsonPath("$.content[0].overdueTasks").value(1))
				.andExpect(jsonPath("$.content[0].workload").value("HIGH"))
				.andExpect(jsonPath("$.content[0].email").value(employee.getEmail()))
				.andExpect(jsonPath("$.content[0].projects[0].name").value("Team A"))
				.andExpect(jsonPath("$.content[0].projects[0].projectRole").value("MEMBER"))
				.andExpect(jsonPath("$.content[1].projects[0].projectRole").value("OWNER"))
				.andExpect(jsonPath("$.content[1].workload").value("LIGHT"));
	}

	/** Pending, completed and overdue tasks, and the estimated time of the pending ones. */
	@Test
	void theWorkloadOfEachPerson() throws Exception {
		createTask(pm, projectId, "Estimated", assignee(employee) + ",\"estimatedMinutes\":90");
		createTask(pm, projectId, "Also", assignee(employee) + ",\"estimatedMinutes\":30");
		createTask(pm, projectId, "Done", assignee(employee) + ",\"status\":\"DONE\",\"estimatedMinutes\":600");
		long old = createTask(pm, projectId, "Done long ago", assignee(employee) + ",\"status\":\"DONE\"");
		jdbc.update("UPDATE tasks SET created_at = NOW(6) - INTERVAL 60 DAY, completed_at = NOW(6) - INTERVAL 31 DAY WHERE id = ?", old);

		mvc.perform(as(pm, get("/api/team").param("sort", "estimatedMinutes,desc"))).andExpect(status().isOk())
				.andExpect(jsonPath("$.content[0].userId").value(employee.getId()))
				.andExpect(jsonPath("$.content[0].openTasks").value(4)).andExpect(jsonPath("$.content[0].overdueTasks").value(1))
				.andExpect(jsonPath("$.content[0].completedTasks").value(1))
				.andExpect(jsonPath("$.content[0].estimatedMinutes").value(120))
				.andExpect(jsonPath("$.content[0].tasksWithoutEstimate").value(2))
				.andExpect(jsonPath("$.content[1].completedTasks").value(0))
				.andExpect(jsonPath("$.content[1].estimatedMinutes").value(0));
		for (String sort : List.of("completedTasks", "overdueTasks")) {
			mvc.perform(as(pm, get("/api/team").param("sort", sort + ",desc")))
					.andExpect(jsonPath("$.content[0].userId").value(employee.getId()));
		}
	}

	@Test
	void employeesSeeTheirOwnTeamOnly() throws Exception {
		mvc.perform(as(employee, get("/api/team")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[*].userId").value(containsInAnyOrder(employee.getId().intValue(), pm.getId().intValue())));
		mvc.perform(as(employee, get("/api/team").param("projectId", String.valueOf(otherProjectId))))
				.andExpect(status().isNotFound());
		mvc.perform(as(createUser(Role.EMPLOYEE), get("/api/team")))
				.andExpect(jsonPath("$.totalElements").value(0));
	}

	@Test
	void adminSeesEveryProjectsMembers() throws Exception {
		mvc.perform(as(createUser(Role.ADMIN), get("/api/team").param("q", stranger.getEmail())))
				.andExpect(jsonPath("$.totalElements").value(1))
				.andExpect(jsonPath("$.content[0].projects[0].name").value("Team B"));
	}

	@Test
	void searchFilterSortAndPaging() throws Exception {
		mvc.perform(as(pm, get("/api/team").param("q", employee.getEmail().toUpperCase())))
				.andExpect(jsonPath("$.totalElements").value(1));
		mvc.perform(as(pm, get("/api/team").param("projectId", String.valueOf(projectId)).param("size", "1").param("page", "1")))
				.andExpect(jsonPath("$.totalElements").value(2))
				.andExpect(jsonPath("$.totalPages").value(2))
				.andExpect(jsonPath("$.content.length()").value(1));
		mvc.perform(as(pm, get("/api/team").param("page", String.valueOf(Integer.MAX_VALUE)).param("size", "100")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(0));
		mvc.perform(as(pm, get("/api/team").param("sort", "email"))).andExpect(status().isBadRequest());
		mvc.perform(as(pm, get("/api/team").param("size", "500"))).andExpect(status().isBadRequest());
	}

	@Test
	void requiresAuthentication() throws Exception {
		mvc.perform(get("/api/team")).andExpect(status().isUnauthorized());
	}
}
