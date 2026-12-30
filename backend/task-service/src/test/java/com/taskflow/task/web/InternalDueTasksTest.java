package com.taskflow.task.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.RestClient;

import com.taskflow.common.internal.InternalTokenService;
import com.taskflow.common.internal.RemoteApiException;
import com.taskflow.common.security.Role;
import com.taskflow.task.api.DueTask;
import com.taskflow.task.api.DueTaskQuery;
import com.taskflow.task.api.HttpDueTaskQuery;
import com.taskflow.testsupport.LocalServiceClient;
import com.taskflow.testsupport.TestUser;

import tools.jackson.databind.json.JsonMapper;

/**
 * Contract test: the real {@link HttpDueTaskQuery} the notification service uses, over real HTTP, against the real
 * endpoint and database.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class InternalDueTasksTest extends TaskTestSupport {

	@LocalServerPort
	private int port;

	@Autowired
	private RestClient.Builder restClient;

	@Autowired
	private InternalTokenService tokens;

	@Autowired
	private JsonMapper jsonMapper;

	private final Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);

	private TestUser pm;
	private TestUser employee;
	private long projectId;

	@BeforeEach
	void seed() throws Exception {
		pm = createUser(Role.PROJECT_MANAGER);
		employee = createUser(Role.EMPLOYEE);
		projectId = createProject(pm, "Due");
		addMember(pm, projectId, employee, "MEMBER");
	}

	private DueTaskQuery client() {
		return new HttpDueTaskQuery(LocalServiceClient.create("task", port, restClient, tokens, jsonMapper));
	}

	private static String dueIn(Instant now, Duration delay) {
		return ",\"dueAt\":\"" + now.plus(delay) + "\"";
	}

	/** What the client returns for this test's assignee (other tests share the database). */
	private List<DueTask> dueWithin(Duration window) {
		return client().dueBetween(now, now.plus(window)).stream()
				.filter(t -> t.assigneeUserId() == employee.getId()).toList();
	}

	@Test
	void assignedUnfinishedTasksInThePeriodAreReturnedSoonestFirst() throws Exception {
		long second = createTask(pm, projectId, "Größe “prüfen” 😀", assignee(employee) + dueIn(now, Duration.ofHours(5)));
		long first = createTask(pm, projectId, "First", assignee(employee) + dueIn(now, Duration.ofHours(3)));
		createTask(pm, projectId, "Later", assignee(employee) + dueIn(now, Duration.ofDays(3)));
		createTask(pm, projectId, "Overdue", assignee(employee) + dueIn(now, Duration.ofHours(-1)));
		createTask(pm, projectId, "No due date", assignee(employee));
		createTask(pm, projectId, "Done", assignee(employee) + dueIn(now, Duration.ofHours(3)) + ",\"status\":\"DONE\"");
		long unassigned = createTask(pm, projectId, "Unassigned", dueIn(now, Duration.ofHours(3)));
		long deleted = createTask(pm, projectId, "Deleted", assignee(employee) + dueIn(now, Duration.ofHours(3)));
		mvc.perform(as(pm, delete("/api/tasks/" + deleted))).andExpect(status().is2xxSuccessful());

		assertThat(dueWithin(Duration.ofHours(24))).containsExactly(
				new DueTask(first, "First", employee.getId(), now.plus(Duration.ofHours(3))),
				new DueTask(second, "Größe “prüfen” 😀", employee.getId(), now.plus(Duration.ofHours(5))));
		assertThat(client().dueBetween(now, now.plus(Duration.ofHours(24)))).extracting(DueTask::taskId)
				.doesNotContain(unassigned);
		// The end is exclusive, the start inclusive.
		assertThat(dueWithin(Duration.ofHours(5))).extracting(DueTask::taskId).containsExactly(first);
		assertThat(client().dueBetween(now.plus(Duration.ofHours(5)), now.plus(Duration.ofHours(6))))
				.extracting(DueTask::taskId).contains(second).doesNotContain(first);
	}

	@Test
	void tasksInArchivedProjectsAreLeftOut() throws Exception {
		createTask(pm, projectId, "Frozen", assignee(employee) + dueIn(now, Duration.ofHours(2)));
		assertThat(dueWithin(Duration.ofHours(24))).hasSize(1);
		projects.archive(projectId);
		assertThat(dueWithin(Duration.ofHours(24))).isEmpty();
	}

	@Test
	void needsAServiceTokenAndABoundedPeriod() throws Exception {
		String path = HttpDueTaskQuery.DUE_PATH;
		String to = now.plus(Duration.ofHours(1)).toString();
		mvc.perform(get(path).param("from", now.toString()).param("to", to)).andExpect(status().isUnauthorized());
		mvc.perform(as(createUser(Role.ADMIN), get(path).param("from", now.toString()).param("to", to)))
				.andExpect(status().isUnauthorized());

		String service = "Bearer " + tokens.token();
		mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, service).param("from", now.toString()))
				.andExpect(status().isBadRequest());
		mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, service).param("from", "yesterday").param("to", to))
				.andExpect(status().isBadRequest());
		mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, service).param("from", to).param("to", now.toString()))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error").value("BAD_REQUEST"));
		assertThat(client().dueBetween(now, now.plus(DueTaskQuery.MAX_WINDOW))).isNotNull();
		assertThatThrownBy(() -> client().dueBetween(now, now.plus(DueTaskQuery.MAX_WINDOW).plusSeconds(1)))
				.isInstanceOfSatisfying(RemoteApiException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
	}
}
