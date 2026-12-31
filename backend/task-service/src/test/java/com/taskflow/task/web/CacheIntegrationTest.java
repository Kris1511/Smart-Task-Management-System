package com.taskflow.task.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;
import com.taskflow.common.security.Role;
import com.taskflow.task.api.TaskAssignments;
import com.taskflow.testsupport.TestUser;

/**
 * FR-10: the dashboard and the task counts per project come from Redis when nothing has changed, and never show an old
 * state after a change made through the API. A change made directly in the database reports nothing, so it shows whether
 * an answer was cached.
 */
class CacheIntegrationTest extends TaskTestSupport {

	@Autowired
	private StringRedisTemplate redis;

	@Autowired
	private TaskAssignments unassign;

	private TestUser pm;
	private TestUser employee;
	private long projectId;
	private long taskId;

	@BeforeEach
	void seed() throws Exception {
		pm = createUser(Role.PROJECT_MANAGER);
		employee = createUser(Role.EMPLOYEE);
		projectId = createProject(pm, "Cached");
		addMember(pm, projectId, employee, "MEMBER");
		taskId = createTask(pm, projectId, "First", assignee(employee));
	}

	private String dashboard(TestUser user) throws Exception {
		return body(user, get("/api/dashboard/summary").param("tz", "Asia/Kolkata"));
	}

	private String insights(TestUser user) throws Exception {
		return body(user, get("/api/dashboard/insights").param("tz", "Asia/Kolkata"));
	}

	private String progress(TestUser user) throws Exception {
		return body(user, get("/api/tasks/progress").param("projectIds", Long.toString(projectId)));
	}

	private String body(TestUser user, MockHttpServletRequestBuilder request) throws Exception {
		return mvc.perform(as(user, request)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
	}

	private static int number(String json, String path) {
		return ((Number) JsonPath.read(json, path)).intValue();
	}

	private void insertBehindTheScenes() {
		jdbc.update("INSERT INTO tasks (project_id, title, reporter_user_id, status, status_rank, priority, priority_rank, created_at,"
				+ " updated_at) VALUES (?, 'Unreported', ?, 'TODO', 0, 'LOW', 0, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))", projectId, pm.getId());
	}

	// ---- Hit ----

	@Test
	void unchangedAnswersComeFromRedis() throws Exception {
		String dashboard = dashboard(pm);
		String progress = progress(pm);
		insertBehindTheScenes();

		assertThat(dashboard(pm)).isEqualTo(dashboard);
		assertThat(progress(pm)).isEqualTo(progress);
		assertThat(redis.hasKey("dashboard:user:" + pm.getId())).isTrue();
		assertThat(redis.hasKey("project:" + projectId + ":task-summary")).isTrue();
		// The counts are the same for everyone who may see the project; the dashboard belongs to one user.
		assertThat(progress(employee)).isEqualTo(progress);
		assertThat(dashboard(employee)).isNotEqualTo(dashboard);
	}

	/** The lists and trends of the dashboard follow the same rules as its figures. */
	@Test
	void insightsAreCachedPerPersonUntilSomethingChanges() throws Exception {
		String before = insights(pm);
		insertBehindTheScenes();
		assertThat(insights(pm)).isEqualTo(before);
		assertThat(redis.hasKey("dashboard:insights:user:" + pm.getId())).isTrue();
		assertThat(insights(employee)).as("not the copy of somebody else").isNotEqualTo(before);

		mvc.perform(as(employee, patch("/api/tasks/" + taskId + "/status"), "{\"status\":\"DONE\"}")).andExpect(status().isOk());
		String after = insights(pm);
		assertThat(number(after, "$.weeks[7].created")).as("the unreported task is counted now").isEqualTo(2);
		assertThat(number(after, "$.weeks[7].completed")).isEqualTo(1);

		projects.removeMemberUnreported(projectId, employee.getId());
		assertThat(number(insights(employee), "$.weeks[7].created")).as("access is asked every time").isZero();
	}

	/** Copies that expire are computed again, so even an unreported change does not stay hidden. */
	@Test
	void anExpiredCopyIsReplaced() throws Exception {
		dashboard(pm);
		progress(pm);
		insertBehindTheScenes();

		redis.delete("dashboard:user:" + pm.getId());
		redis.delete("project:" + projectId + ":task-summary");

		assertThat(number(dashboard(pm), "$.statusDistribution[0].count")).isEqualTo(2);
		assertThat(number(progress(pm), "$[0].total")).isEqualTo(2);
	}

	// ---- Every kind of change ----

	private interface Change {
		void make() throws Exception;
	}

	/** The change must show at once for everybody who sees the project, whoever made it. */
	private void assertEveryoneSeesFreshData(Change change) throws Exception {
		TestUser admin = createUser(Role.ADMIN);
		String[] before = { dashboard(pm), dashboard(employee), dashboard(admin) };
		progress(pm);
		insertBehindTheScenes();
		assertThat(number(dashboard(pm), "$.statusDistribution[0].count")).as("still from the copy").isEqualTo(1);
		assertThat(number(progress(pm), "$[0].total")).as("still from the copy").isEqualTo(1);

		change.make();

		// Not only recomputed, but from the new state: the unreported task is counted now.
		assertThat(JsonPath.<String>read(dashboard(pm), "$.generatedAt")).isNotEqualTo(JsonPath.read(before[0], "$.generatedAt"));
		assertThat(JsonPath.<String>read(dashboard(employee), "$.generatedAt")).isNotEqualTo(JsonPath.read(before[1], "$.generatedAt"));
		assertThat(JsonPath.<String>read(dashboard(admin), "$.generatedAt")).isNotEqualTo(JsonPath.read(before[2], "$.generatedAt"));
		Integer stored = jdbc.queryForObject("SELECT COUNT(*) FROM tasks WHERE project_id = ? AND deleted_at IS NULL", Integer.class, projectId);
		Integer todo = jdbc.queryForObject("SELECT COUNT(*) FROM tasks WHERE project_id = ? AND deleted_at IS NULL AND status = 'TODO'",
				Integer.class, projectId);
		assertThat(number(progress(pm), "$[0].total")).isEqualTo(stored);
		assertThat(number(dashboard(pm), "$.statusDistribution[0].count")).isEqualTo(todo);
	}

	@Test
	void creatingATask() throws Exception {
		assertEveryoneSeesFreshData(() -> createTask(pm, projectId, "Second", ""));
	}

	@Test
	void changingATasksStatus() throws Exception {
		assertEveryoneSeesFreshData(() -> mvc.perform(as(employee, patch("/api/tasks/" + taskId + "/status"), "{\"status\":\"DONE\"}"))
				.andExpect(status().isOk()));
		assertThat(number(progress(pm), "$[0].done")).isEqualTo(1);
	}

	@Test
	void editingATask() throws Exception {
		assertEveryoneSeesFreshData(() -> mvc.perform(as(pm, put("/api/tasks/" + taskId),
				"{\"title\":\"First\",\"status\":\"BLOCKED\",\"priority\":\"URGENT\"}")).andExpect(status().isOk()));
	}

	@Test
	void deletingATask() throws Exception {
		assertEveryoneSeesFreshData(() -> mvc.perform(as(pm, delete("/api/tasks/" + taskId))).andExpect(status().isNoContent()));
	}

	@Test
	void commentingOnATask() throws Exception {
		assertEveryoneSeesFreshData(() -> mvc.perform(as(employee, post("/api/tasks/" + taskId + "/comments"), "{\"body\":\"Started\"}"))
				.andExpect(status().isCreated()));
	}

	@Test
	void unassigningAMemberWhoIsBeingRemoved() throws Exception {
		assertEveryoneSeesFreshData(() -> unassign.unassignOpenTasks(projectId, employee.getId(), pm.getId()));
	}

	@Test
	void addingAMember() throws Exception {
		assertThat(JsonPath.<Double>read(dashboard(pm), "$.kpis.utilizationRate")).isEqualTo(0.5);
		addMember(pm, projectId, createUser(Role.EMPLOYEE), "MEMBER");
		assertThat(JsonPath.<Double>read(dashboard(pm), "$.kpis.utilizationRate")).isEqualTo(0.3333);
	}

	@Test
	void aRefusedChangeAndAChangeElsewhereKeepTheCopies() throws Exception {
		String dashboard = dashboard(pm);
		mvc.perform(as(employee, delete("/api/tasks/" + taskId))).andExpect(status().isForbidden());
		TestUser other = createUser(Role.PROJECT_MANAGER);
		createTask(other, createProject(other, "Elsewhere"), "Not yours", "");

		assertThat(dashboard(pm)).isEqualTo(dashboard);
	}

	// ---- Never at the cost of access rules ----

	@Test
	void losingAccessCountsAtOnceEvenIfNobodyReportsIt() throws Exception {
		assertThat(number(dashboard(employee), "$.kpis.activeProjects")).isEqualTo(1);
		assertThat(progress(employee)).contains("\"projectId\":" + projectId);

		projects.removeMemberUnreported(projectId, employee.getId());

		String after = dashboard(employee);
		assertThat(number(after, "$.kpis.activeProjects")).isZero();
		assertThat(number(after, "$.statusDistribution[0].count")).isZero();
		assertThat(progress(employee)).isEqualTo("[]");
	}

	@Test
	void anotherUserNeverGetsACopy() throws Exception {
		dashboard(pm);
		progress(pm);
		TestUser outsider = createUser(Role.PROJECT_MANAGER);

		assertThat(number(dashboard(outsider), "$.kpis.activeProjects")).isZero();
		assertThat(progress(outsider)).isEqualTo("[]");
	}

	@Test
	void withoutTheProjectServiceTheCopiesAreNotUsed() throws Exception {
		dashboard(pm);
		progress(pm);
		projects.setReachable(false);
		try {
			mvc.perform(as(pm, get("/api/dashboard/summary").param("tz", "Asia/Kolkata"))).andExpect(status().isServiceUnavailable());
			mvc.perform(as(pm, get("/api/tasks/progress").param("projectIds", Long.toString(projectId))))
					.andExpect(status().isServiceUnavailable());
		} finally {
			projects.setReachable(true);
		}
	}

	@Test
	void anotherTimeZoneIsComputedSeparately() throws Exception {
		dashboard(pm);
		MvcResult utc = mvc.perform(as(pm, get("/api/dashboard/summary"))).andExpect(status().isOk()).andReturn();
		assertThat(json(utc, "$.timeZone")).isEqualTo("UTC");
	}

	@Test
	void copiesHoldNoEmailAddresses() throws Exception {
		dashboard(pm);
		progress(pm);
		assertThat(redis.opsForValue().get("dashboard:user:" + pm.getId())).contains(employee.getFullName()).doesNotContain("@");
		assertThat(redis.opsForValue().get("project:" + projectId + ":task-summary")).doesNotContain("@");
	}
}
