package com.taskflow.task.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

import com.taskflow.common.internal.InternalTokenService;
import com.taskflow.common.security.Role;
import com.taskflow.task.api.HttpTaskAssignments;
import com.taskflow.task.api.TaskAssignments;
import com.taskflow.testsupport.LocalServiceClient;
import com.taskflow.testsupport.TestUser;

import tools.jackson.databind.json.JsonMapper;

/**
 * Contract test: the real {@link HttpTaskAssignments} the project service uses before it removes a member, over real
 * HTTP, against the real endpoint and database.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class InternalUnassignTest extends TaskTestSupport {

	@LocalServerPort
	private int port;

	@Autowired
	private RestClient.Builder restClient;

	@Autowired
	private InternalTokenService tokens;

	@Autowired
	private JsonMapper jsonMapper;

	private TaskAssignments client() {
		return new HttpTaskAssignments(LocalServiceClient.create("task", port, restClient, tokens, jsonMapper));
	}

	@Test
	void removingAMemberUnassignsTheirUnfinishedTasks() throws Exception {
		TestUser pm = createUser(Role.PROJECT_MANAGER);
		TestUser leaver = createUser(Role.EMPLOYEE);
		TestUser stayer = createUser(Role.EMPLOYEE);
		long projectId = createProject(pm, "Turnover");
		long otherProject = createProject(pm, "Elsewhere");
		addMember(pm, projectId, leaver, "MEMBER");
		addMember(pm, projectId, stayer, "MEMBER");
		addMember(pm, otherProject, leaver, "MEMBER");
		long open = createTask(pm, projectId, "Open", assignee(leaver) + ",\"status\":\"IN_PROGRESS\"");
		long finished = createTask(pm, projectId, "Finished", assignee(leaver) + ",\"status\":\"DONE\"");
		long stayersTask = createTask(pm, projectId, "Stayer's", assignee(stayer));
		long elsewhere = createTask(pm, otherProject, "Elsewhere", assignee(leaver));

		// What the project service does when a member is removed.
		client().unassignOpenTasks(projectId, leaver.getId(), pm.getId());
		projects.removeMember(projectId, leaver.getId());

		mvc.perform(as(pm, get("/api/tasks/" + open))).andExpect(jsonPath("$.assignee").value(nullValue()));
		mvc.perform(as(pm, get("/api/tasks/" + open + "/history")))
				.andExpect(jsonPath("$[1].type").value("ASSIGNEE_CHANGED"))
				.andExpect(jsonPath("$[1].oldValue").value(leaver.getFullName()))
				.andExpect(jsonPath("$[1].newValue").value(nullValue()))
				.andExpect(jsonPath("$[1].actor.id").value(pm.getId()));
		// Completed work keeps its assignee; other people and other projects are untouched.
		mvc.perform(as(pm, get("/api/tasks/" + finished))).andExpect(jsonPath("$.assignee.id").value(leaver.getId()));
		mvc.perform(as(pm, get("/api/tasks/" + stayersTask))).andExpect(jsonPath("$.assignee.id").value(stayer.getId()));
		mvc.perform(as(pm, get("/api/tasks/" + elsewhere))).andExpect(jsonPath("$.assignee.id").value(leaver.getId()));
		// The removed member no longer sees the project's tasks.
		mvc.perform(as(leaver, get("/api/tasks/" + finished))).andExpect(status().isNotFound());
		mvc.perform(as(leaver, patch("/api/tasks/" + open + "/status"), "{\"status\":\"DONE\"}"))
				.andExpect(status().isNotFound());

		// Repeating the call (a retry) changes nothing and adds nothing to the history.
		client().unassignOpenTasks(projectId, leaver.getId(), pm.getId());
		mvc.perform(as(pm, get("/api/tasks/" + open + "/history"))).andExpect(jsonPath("$.length()").value(2));
	}

	@Test
	void onlyServicesMayUnassignAndIncompleteRequestsAreRefused() throws Exception {
		TestUser pm = createUser(Role.PROJECT_MANAGER);
		long projectId = createProject(pm, "Guarded");
		long taskId = createTask(pm, projectId, "Mine", assignee(pm));
		String body = "{\"projectId\":" + projectId + ",\"userId\":" + pm.getId() + ",\"removedByUserId\":1}";

		mvc.perform(post(HttpTaskAssignments.UNASSIGN_PATH).contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isUnauthorized());
		mvc.perform(as(createUser(Role.ADMIN), post(HttpTaskAssignments.UNASSIGN_PATH), body))
				.andExpect(status().isUnauthorized());
		for (String bad : List.of("{}", "{\"projectId\":" + projectId + "}", body.replace("\"removedByUserId\":1", "\"removedByUserId\":0"))) {
			mvc.perform(post(HttpTaskAssignments.UNASSIGN_PATH).header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.token())
					.contentType(MediaType.APPLICATION_JSON).content(bad)).andExpect(status().isBadRequest());
		}
		assertThat(jdbc.queryForObject("SELECT assignee_user_id FROM tasks WHERE id = ?", Long.class, taskId)).isEqualTo(pm.getId());
	}
}
