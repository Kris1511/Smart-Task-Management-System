package com.taskflow.task.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

import com.taskflow.common.security.Role;
import com.taskflow.testsupport.TestUser;

/** FR-05 / FR-06: creating, viewing, editing, status changes and deleting tasks, and who may do each. */
class TaskIntegrationTest extends TaskTestSupport {

	@Test
	void managerCreatesAndAssignsTask() throws Exception {
		TestUser pm = createUser(Role.PROJECT_MANAGER);
		TestUser employee = createUser(Role.EMPLOYEE);
		long projectId = createProject(pm, "Website");
		addMember(pm, projectId, employee, "MEMBER");

		String body = "{\"projectId\":" + projectId + ",\"title\":\"  Build login page \",\"description\":\"Form + API\","
				+ "\"assigneeUserId\":" + employee.getId() + ",\"priority\":\"HIGH\",\"dueAt\":\"2030-01-31T17:00:00Z\"}";
		String location = mvc.perform(as(pm, post("/api/tasks"), body))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.title").value("Build login page"))
				.andExpect(jsonPath("$.project.id").value(projectId))
				.andExpect(jsonPath("$.project.name").value("Website"))
				.andExpect(jsonPath("$.status").value("TODO"))
				.andExpect(jsonPath("$.priority").value("HIGH"))
				.andExpect(jsonPath("$.assignee.id").value(employee.getId()))
				.andExpect(jsonPath("$.assignee.fullName").value(employee.getFullName()))
				.andExpect(jsonPath("$.reporter.id").value(pm.getId()))
				.andExpect(jsonPath("$.dueAt").value("2030-01-31T17:00:00Z"))
				.andExpect(jsonPath("$.overdue").value(false))
				.andExpect(jsonPath("$.completedAt").value(nullValue()))
				.andExpect(jsonPath("$.canEdit").value(true))
				.andExpect(jsonPath("$.canChangeStatus").value(true))
				.andReturn().getResponse().getHeader(HttpHeaders.LOCATION);

		// The assignee sees the task and may change its status, but not edit it.
		mvc.perform(as(employee, get(location)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.canEdit").value(false))
				.andExpect(jsonPath("$.canChangeStatus").value(true))
				.andExpect(jsonPath("$.canComment").value(true));
		mvc.perform(as(pm, get(location + "/history")))
				.andExpect(jsonPath("$.length()").value(1))
				.andExpect(jsonPath("$[0].type").value("CREATED"))
				.andExpect(jsonPath("$[0].actor.id").value(pm.getId()));
	}

	@Test
	void onlyProjectManagersAndAdminsCreateTasks() throws Exception {
		TestUser pm = createUser(Role.PROJECT_MANAGER);
		TestUser employee = createUser(Role.EMPLOYEE);
		TestUser otherPm = createUser(Role.PROJECT_MANAGER);
		TestUser admin = createUser(Role.ADMIN);
		long projectId = createProject(pm, "Restricted");
		addMember(pm, projectId, employee, "MEMBER");
		addMember(pm, projectId, otherPm, "MEMBER");
		String body = "{\"projectId\":" + projectId + ",\"title\":\"T\"}";

		mvc.perform(as(employee, post("/api/tasks"), body)).andExpect(status().isForbidden());
		// A project manager who is only a plain member of this project cannot create tasks in it.
		mvc.perform(as(otherPm, post("/api/tasks"), body)).andExpect(status().isForbidden());
		mvc.perform(as(createUser(Role.PROJECT_MANAGER), post("/api/tasks"), body)).andExpect(status().isNotFound());
		mvc.perform(as(admin, post("/api/tasks"), body)).andExpect(status().isCreated());
		mvc.perform(post("/api/tasks").contentType("application/json").content(body))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void assigneeMustBeAnActiveProjectMember() throws Exception {
		TestUser pm = createUser(Role.PROJECT_MANAGER);
		TestUser outsider = createUser(Role.EMPLOYEE);
		long projectId = createProject(pm, "Assignees");

		mvc.perform(as(pm, post("/api/tasks"),
				"{\"projectId\":" + projectId + ",\"title\":\"T\"" + assignee(outsider) + "}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("The assignee must be an active member of the task's project."));

		TestUser member = createUser(Role.EMPLOYEE);
		addMember(pm, projectId, member, "MEMBER");
		member.setActive(false);
		mvc.perform(as(pm, post("/api/tasks"),
				"{\"projectId\":" + projectId + ",\"title\":\"T\"" + assignee(member) + "}"))
				.andExpect(status().isBadRequest());
	}

	@Test
	void invalidInputIsRejected() throws Exception {
		TestUser pm = createUser(Role.PROJECT_MANAGER);
		long projectId = createProject(pm, "Validation");

		mvc.perform(as(pm, post("/api/tasks"), "{\"projectId\":" + projectId + ",\"title\":\"  \"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors[0].field").value("title"));
		mvc.perform(as(pm, post("/api/tasks"), "{\"title\":\"T\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors[0].field").value("projectId"));
		mvc.perform(as(pm, post("/api/tasks"), "{\"projectId\":" + projectId + ",\"title\":\"T\",\"status\":\"STARTED\"}"))
				.andExpect(status().isBadRequest());
		mvc.perform(as(pm, post("/api/tasks"), "{\"projectId\":" + projectId + ",\"title\":\"T\",\"priority\":\"CRITICAL\"}"))
				.andExpect(status().isBadRequest());
		mvc.perform(as(pm, post("/api/tasks"),
				"{\"projectId\":" + projectId + ",\"title\":\"" + "x".repeat(201) + "\"}"))
				.andExpect(status().isBadRequest());
	}

	@Test
	void nonMembersCannotSeeTasks() throws Exception {
		TestUser pm = createUser(Role.PROJECT_MANAGER);
		TestUser outsider = createUser(Role.EMPLOYEE);
		long projectId = createProject(pm, "Secret");
		long taskId = createTask(pm, projectId, "Hidden", "");

		mvc.perform(as(outsider, get("/api/tasks/" + taskId)))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.message").value("Task " + taskId + " was not found."));
		mvc.perform(as(outsider, patch("/api/tasks/" + taskId + "/status"), "{\"status\":\"DONE\"}"))
				.andExpect(status().isNotFound());
		mvc.perform(as(outsider, put("/api/tasks/" + taskId), "{\"title\":\"X\",\"status\":\"TODO\",\"priority\":\"LOW\"}"))
				.andExpect(status().isNotFound());
		mvc.perform(as(outsider, delete("/api/tasks/" + taskId))).andExpect(status().isNotFound());
		mvc.perform(as(outsider, get("/api/tasks/" + taskId + "/comments"))).andExpect(status().isNotFound());
		mvc.perform(as(outsider, get("/api/tasks/" + taskId + "/history"))).andExpect(status().isNotFound());
		// An administrator sees every task.
		mvc.perform(as(createUser(Role.ADMIN), get("/api/tasks/" + taskId)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.canEdit").value(true));
	}

	@Test
	void assigneeAndManagersChangeStatusOthersCannot() throws Exception {
		TestUser pm = createUser(Role.PROJECT_MANAGER);
		TestUser assignee = createUser(Role.EMPLOYEE);
		TestUser colleague = createUser(Role.EMPLOYEE);
		long projectId = createProject(pm, "Workflow");
		addMember(pm, projectId, assignee, "MEMBER");
		addMember(pm, projectId, colleague, "MEMBER");
		long taskId = createTask(pm, projectId, "Do it", assignee(assignee));
		String url = "/api/tasks/" + taskId + "/status";

		mvc.perform(as(assignee, patch(url), "{\"status\":\"IN_PROGRESS\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("IN_PROGRESS"));
		mvc.perform(as(colleague, patch(url), "{\"status\":\"DONE\"}"))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.message").value("Only the task's assignee or the project's managers can change its status."));
		mvc.perform(as(colleague, get("/api/tasks/" + taskId)))
				.andExpect(jsonPath("$.canChangeStatus").value(false));
		mvc.perform(as(assignee, patch(url), "{\"status\":\"WAITING\"}")).andExpect(status().isBadRequest());
		mvc.perform(as(assignee, patch(url), "{}")).andExpect(status().isBadRequest());

		// DONE records the completion time; reopening clears it.
		mvc.perform(as(assignee, patch(url), "{\"status\":\"DONE\"}"))
				.andExpect(jsonPath("$.completedAt").isNotEmpty());
		mvc.perform(as(pm, patch(url), "{\"status\":\"IN_REVIEW\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.completedAt").value(nullValue()));
		// Setting the current status again is not a change.
		mvc.perform(as(pm, patch(url), "{\"status\":\"IN_REVIEW\"}")).andExpect(status().isOk());

		mvc.perform(as(pm, get("/api/tasks/" + taskId + "/history")))
				.andExpect(jsonPath("$.length()").value(4))
				.andExpect(jsonPath("$[1].type").value("STATUS_CHANGED"))
				.andExpect(jsonPath("$[1].oldValue").value("TODO"))
				.andExpect(jsonPath("$[1].newValue").value("IN_PROGRESS"))
				.andExpect(jsonPath("$[1].actor.id").value(assignee.getId()))
				.andExpect(jsonPath("$[3].newValue").value("IN_REVIEW"));
	}

	@Test
	void blockedTasksAreUnblockedBeforeTheyAreDoneAndFinishedOnesReopenedBeforeTheyAreBlocked() throws Exception {
		TestUser pm = createUser(Role.PROJECT_MANAGER);
		long projectId = createProject(pm, "Rules");
		long taskId = createTask(pm, projectId, "Step by step", ",\"status\":\"BLOCKED\"");
		String url = "/api/tasks/" + taskId;

		mvc.perform(as(pm, get(url))).andExpect(jsonPath("$.allowedStatuses", contains("TODO", "IN_PROGRESS", "IN_REVIEW")));
		mvc.perform(as(pm, patch(url + "/status"), "{\"status\":\"DONE\"}")).andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value("A blocked task cannot be done. Unblock it first."));
		mvc.perform(as(pm, patch(url + "/status"), "{\"status\":\"IN_PROGRESS\"}")).andExpect(status().isOk())
				.andExpect(jsonPath("$.allowedStatuses", contains("TODO", "IN_REVIEW", "DONE", "BLOCKED")));
		mvc.perform(as(pm, patch(url + "/status"), "{\"status\":\"DONE\"}")).andExpect(status().isOk());
		mvc.perform(as(pm, put(url), "{\"title\":\"Step by step\",\"status\":\"BLOCKED\",\"priority\":\"LOW\"}"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value("A finished task cannot be blocked. Reopen it first."));

		TestUser member = createUser(Role.EMPLOYEE);
		addMember(pm, projectId, member, "MEMBER");
		mvc.perform(as(member, get(url))).andExpect(jsonPath("$.allowedStatuses.length()").value(0));
	}

	@Test
	void anEditNeverOverwritesWhatSomebodyElseSavedMeanwhile() throws Exception {
		TestUser pm = createUser(Role.PROJECT_MANAGER);
		long taskId = createTask(pm, createProject(pm, "Two editors"), "Original", ",\"estimatedMinutes\":60");
		String url = "/api/tasks/" + taskId;
		String version = json(mvc.perform(as(pm, get(url))).andReturn(), "$.version");
		String edit = "{\"title\":\"%s\",\"status\":\"TODO\",\"priority\":\"LOW\",\"estimatedMinutes\":%s,\"version\":" + version + "}";

		mvc.perform(as(pm, put(url), edit.formatted("First", 120))).andExpect(status().isOk())
				.andExpect(jsonPath("$.estimatedMinutes").value(120));
		mvc.perform(as(pm, put(url), edit.formatted("Second", 30))).andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value("This task was changed by someone else. Reload it and make your changes again."));
		mvc.perform(as(pm, get(url))).andExpect(jsonPath("$.title").value("First"));
		mvc.perform(as(pm, get(url + "/history")))
				.andExpect(jsonPath("$[3].type").value("ESTIMATE_CHANGED"))
				.andExpect(jsonPath("$[3].oldValue").value("60"))
				.andExpect(jsonPath("$[3].newValue").value("120"));
		mvc.perform(as(pm, put(url), "{\"title\":\"T\",\"status\":\"TODO\",\"priority\":\"LOW\",\"estimatedMinutes\":0}"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors[0].field").value("estimatedMinutes"));
	}

	@Test
	void managerEditsTaskAndEachChangeIsRecorded() throws Exception {
		TestUser pm = createUser(Role.PROJECT_MANAGER);
		TestUser first = createUser(Role.EMPLOYEE);
		TestUser second = createUser(Role.EMPLOYEE);
		long projectId = createProject(pm, "Edits");
		addMember(pm, projectId, first, "MEMBER");
		addMember(pm, projectId, second, "MEMBER");
		long taskId = createTask(pm, projectId, "Draft", assignee(first));
		String url = "/api/tasks/" + taskId;

		mvc.perform(as(first, put(url), "{\"title\":\"Mine now\",\"status\":\"TODO\",\"priority\":\"LOW\"}"))
				.andExpect(status().isForbidden());

		mvc.perform(as(pm, put(url), "{\"title\":\"Final\",\"description\":\"Details\",\"assigneeUserId\":"
				+ second.getId() + ",\"status\":\"BLOCKED\",\"priority\":\"URGENT\",\"dueAt\":\"2030-02-01T00:00:00Z\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.title").value("Final"))
				.andExpect(jsonPath("$.description").value("Details"))
				.andExpect(jsonPath("$.assignee.id").value(second.getId()))
				.andExpect(jsonPath("$.status").value("BLOCKED"))
				.andExpect(jsonPath("$.priority").value("URGENT"))
				.andExpect(jsonPath("$.dueAt").value("2030-02-01T00:00:00Z"));

		mvc.perform(as(pm, get(url + "/history")))
				.andExpect(jsonPath("$.length()").value(6))
				.andExpect(jsonPath("$[1].type").value("DETAILS_CHANGED"))
				.andExpect(jsonPath("$[2].type").value("ASSIGNEE_CHANGED"))
				.andExpect(jsonPath("$[2].oldValue").value(first.getFullName()))
				.andExpect(jsonPath("$[2].newValue").value(second.getFullName()))
				.andExpect(jsonPath("$[3].type").value("STATUS_CHANGED"))
				.andExpect(jsonPath("$[4].type").value("PRIORITY_CHANGED"))
				.andExpect(jsonPath("$[5].type").value("DUE_DATE_CHANGED"))
				.andExpect(jsonPath("$[5].oldValue").value(nullValue()))
				.andExpect(jsonPath("$[5].newValue").value("2030-02-01T00:00:00Z"));

		// Clearing the assignee and due date is allowed; assigning a non-member is not.
		mvc.perform(as(pm, put(url), "{\"title\":\"Final\",\"status\":\"BLOCKED\",\"priority\":\"URGENT\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.assignee").value(nullValue()))
				.andExpect(jsonPath("$.dueAt").value(nullValue()));
		mvc.perform(as(pm, put(url), "{\"title\":\"Final\",\"status\":\"BLOCKED\",\"priority\":\"URGENT\",\"assigneeUserId\":"
				+ createUser(Role.EMPLOYEE).getId() + "}"))
				.andExpect(status().isBadRequest());
	}

	@Test
	void managerDeletesTaskWhichThenDisappears() throws Exception {
		TestUser pm = createUser(Role.PROJECT_MANAGER);
		TestUser employee = createUser(Role.EMPLOYEE);
		long projectId = createProject(pm, "Cleanup");
		addMember(pm, projectId, employee, "MEMBER");
		long taskId = createTask(pm, projectId, "Obsolete", assignee(employee));

		mvc.perform(as(employee, delete("/api/tasks/" + taskId))).andExpect(status().isForbidden());
		mvc.perform(as(pm, delete("/api/tasks/" + taskId))).andExpect(status().isNoContent());
		mvc.perform(as(pm, get("/api/tasks/" + taskId))).andExpect(status().isNotFound());
		mvc.perform(as(pm, delete("/api/tasks/" + taskId))).andExpect(status().isNotFound());
		mvc.perform(as(pm, get("/api/tasks").param("projectId", String.valueOf(projectId))))
				.andExpect(jsonPath("$.totalElements").value(0));
		// The row is kept (soft delete) with its history.
		Integer kept = jdbc.queryForObject("SELECT COUNT(*) FROM tasks WHERE id = ? AND deleted_at IS NOT NULL",
				Integer.class, taskId);
		org.assertj.core.api.Assertions.assertThat(kept).isEqualTo(1);
	}

	@Test
	void unknownTaskIsNotFound() throws Exception {
		TestUser admin = createUser(Role.ADMIN);
		mvc.perform(as(admin, get("/api/tasks/999999999"))).andExpect(status().isNotFound());
		mvc.perform(as(admin, get("/api/tasks/abc"))).andExpect(status().isBadRequest());
		mvc.perform(get("/api/tasks/1")).andExpect(status().isUnauthorized())
				.andExpect(header().doesNotExist(HttpHeaders.LOCATION));
	}

	/** Access is decided by the project service: while it cannot be asked, nobody gets in and nothing changes. */
	@Test
	void nothingIsShownOrChangedWhenTheProjectServiceIsUnreachable() throws Exception {
		TestUser pm = createUser(Role.PROJECT_MANAGER);
		TestUser admin = createUser(Role.ADMIN);
		long projectId = createProject(pm, "Unreachable");
		long taskId = createTask(pm, projectId, "Safe", "");

		projects.setReachable(false);
		try {
			for (TestUser user : List.of(pm, admin)) {
				mvc.perform(as(user, get("/api/tasks"))).andExpect(status().isServiceUnavailable())
						.andExpect(jsonPath("$.error").value("SERVICE_UNAVAILABLE"));
				mvc.perform(as(user, get("/api/tasks/" + taskId))).andExpect(status().isServiceUnavailable());
				mvc.perform(as(user, patch("/api/tasks/" + taskId + "/status"), "{\"status\":\"DONE\"}"))
						.andExpect(status().isServiceUnavailable());
				mvc.perform(as(user, delete("/api/tasks/" + taskId))).andExpect(status().isServiceUnavailable());
				mvc.perform(as(user, post("/api/tasks"), "{\"projectId\":" + projectId + ",\"title\":\"Lost\"}"))
						.andExpect(status().isServiceUnavailable());
			}
		}
		finally {
			projects.setReachable(true);
		}

		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM tasks WHERE project_id = ?", Long.class, projectId)).isEqualTo(1);
		mvc.perform(as(pm, get("/api/tasks/" + taskId))).andExpect(jsonPath("$.status").value("TODO"));
	}

	@Test
	void taskIsNotCreatedWhenTheAuthServiceIsUnreachable() throws Exception {
		TestUser pm = createUser(Role.PROJECT_MANAGER);
		long projectId = createProject(pm, "Outage");

		directory.setReachable(false);
		try {
			mvc.perform(as(pm, post("/api/tasks"), "{\"projectId\":" + projectId + ",\"title\":\"Lost\"}"))
					.andExpect(status().isServiceUnavailable())
					.andExpect(jsonPath("$.error").value("SERVICE_UNAVAILABLE"));
		}
		finally {
			directory.setReachable(true);
		}

		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM tasks WHERE project_id = ?", Long.class, projectId)).isZero();
	}
}
