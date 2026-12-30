package com.taskflow.task.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

import com.taskflow.common.security.Role;
import com.taskflow.testsupport.TestUser;

/** FR-06 comments, and how project membership changes affect tasks. */
class TaskActivityIntegrationTest extends TaskTestSupport {

	@Test
	void membersCommentOutsidersCannot() throws Exception {
		TestUser pm = createUser(Role.PROJECT_MANAGER);
		TestUser employee = createUser(Role.EMPLOYEE);
		TestUser outsider = createUser(Role.EMPLOYEE);
		long projectId = createProject(pm, "Discussion");
		addMember(pm, projectId, employee, "MEMBER");
		long taskId = createTask(pm, projectId, "Discuss", "");
		String url = "/api/tasks/" + taskId + "/comments";

		long commentId = Long.parseLong(json(mvc.perform(as(employee, post(url), "{\"body\":\"  Started on this \"}"))
				.andExpect(status().isCreated())
				.andExpect(header().exists(HttpHeaders.LOCATION))
				.andExpect(jsonPath("$.body").value("Started on this"))
				.andExpect(jsonPath("$.author.id").value(employee.getId()))
				.andExpect(jsonPath("$.author.fullName").value(employee.getFullName()))
				.andExpect(jsonPath("$.createdAt").isNotEmpty())
				.andReturn(), "$.id"));
		mvc.perform(as(pm, post(url), "{\"body\":\"Thanks\"}")).andExpect(status().isCreated());

		mvc.perform(as(pm, get(url)))
				.andExpect(jsonPath("$.length()").value(2))
				.andExpect(jsonPath("$[0].id").value(commentId))
				.andExpect(jsonPath("$[1].body").value("Thanks"));
		mvc.perform(as(outsider, post(url), "{\"body\":\"Hi\"}")).andExpect(status().isNotFound());
		mvc.perform(as(employee, post(url), "{\"body\":\" \"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors[0].field").value("body"));
		mvc.perform(as(employee, post(url), "{\"body\":\"" + "x".repeat(2001) + "\"}"))
				.andExpect(status().isBadRequest());

		// Archived projects are read-only, comments included.
		projects.archive(projectId);
		mvc.perform(as(employee, post(url), "{\"body\":\"Late\"}")).andExpect(status().isConflict());
		mvc.perform(as(employee, get(url))).andExpect(status().isOk());
	}

	@Test
	void projectManagersOfTheProjectManageItsTasks() throws Exception {
		TestUser owner = createUser(Role.PROJECT_MANAGER);
		TestUser coManager = createUser(Role.PROJECT_MANAGER);
		long projectId = createProject(owner, "Co-managed");
		addMember(owner, projectId, coManager, "MANAGER");

		long taskId = createTask(coManager, projectId, "By co-manager", "");
		mvc.perform(as(owner, get("/api/tasks/" + taskId)))
				.andExpect(jsonPath("$.reporter.id").value(coManager.getId()))
				.andExpect(jsonPath("$.canEdit").value(true));
		mvc.perform(as(coManager, delete("/api/tasks/" + taskId))).andExpect(status().isNoContent());
	}
}
