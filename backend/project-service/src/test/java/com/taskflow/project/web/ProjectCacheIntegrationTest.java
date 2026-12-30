package com.taskflow.project.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.ResultActions;

import com.taskflow.common.cache.ProjectCache;
import com.taskflow.common.security.CurrentUser;
import com.taskflow.common.security.Role;
import com.taskflow.project.service.ProjectAccess;
import com.taskflow.support.IntegrationTestSupport;
import com.taskflow.testsupport.TestUser;

/**
 * FR-10: owner name and member count of a project come from Redis when nothing has changed; the project itself and the
 * caller's rights never do. A row written directly to the database reports nothing, so it shows whether an answer was
 * cached.
 */
class ProjectCacheIntegrationTest extends IntegrationTestSupport {

	@Autowired
	private StringRedisTemplate redis;

	@Autowired
	private ProjectCache cache;

	/** Only for the test that changes something in the middle of a request. */
	@MockitoSpyBean
	private ProjectAccess access;

	private TestUser pm;
	private long projectId;

	@BeforeEach
	void seed() throws Exception {
		pm = createUser(Role.PROJECT_MANAGER);
		projectId = createProject(pm, "Cached");
	}

	private ResultActions read(TestUser user) throws Exception {
		return mvc.perform(as(user, get("/api/projects/" + projectId)));
	}

	private void assertMembers(int expected) throws Exception {
		read(pm).andExpect(status().isOk()).andExpect(jsonPath("$.memberCount").value(expected))
				.andExpect(jsonPath("$.owner.fullName").value(pm.getFullName()));
		mvc.perform(as(pm, get("/api/projects"))).andExpect(jsonPath("$.content[0].memberCount").value(expected));
	}

	private void insertMemberBehindTheScenes() {
		jdbc.update("INSERT INTO project_members (project_id, user_id, project_role, joined_at) VALUES (?, ?, 'MEMBER', UTC_TIMESTAMP(6))",
				projectId, createUser(Role.EMPLOYEE).getId());
	}

	@Test
	void unchangedDetailsComeFromRedisForListAndDetails() throws Exception {
		assertMembers(1);
		insertMemberBehindTheScenes();
		assertMembers(1);

		assertThat(redis.opsForValue().get("project:" + projectId)).contains(pm.getFullName()).doesNotContain("@");
		redis.delete("project:" + projectId); // as if expired
		assertMembers(2);
	}

	@Test
	void everyMembershipChangeShowsAtOnce() throws Exception {
		assertMembers(1);
		TestUser employee = createUser(Role.EMPLOYEE);
		addMember(pm, projectId, employee, "MEMBER");
		assertMembers(2);

		mvc.perform(as(pm, delete("/api/projects/" + projectId + "/members/" + employee.getId()))).andExpect(status().isNoContent());
		assertMembers(1);
	}

	/** Dashboards in the task service depend on these marks. */
	@Test
	void everyWriteMarksTheProjectAsChanged() throws Exception {
		TestUser colleague = createUser(Role.PROJECT_MANAGER);
		String member = "/api/projects/" + projectId + "/members/" + colleague.getId();
		assertMarks(() -> addMember(pm, projectId, colleague, "MEMBER"));
		assertMarks(() -> mvc.perform(as(pm, patch(member),
				"{\"projectRole\":\"MANAGER\"}")).andExpect(status().isOk()));
		assertMarks(() -> mvc.perform(as(pm, delete(member))).andExpect(status().isNoContent()));
		assertMarks(() -> mvc.perform(as(pm, put("/api/projects/" + projectId), "{\"name\":\"Renamed\",\"status\":\"ON_HOLD\"}"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Renamed")));
		assertMarks(() -> mvc.perform(as(pm, delete("/api/projects/" + projectId))).andExpect(status().isNoContent()));
		assertMarks(() -> mvc.perform(as(pm, post("/api/projects/" + projectId + "/restore"))).andExpect(status().isOk()));
	}

	private interface Change {
		void make() throws Exception;
	}

	private void assertMarks(Change change) throws Exception {
		String before = redis.opsForValue().get("project:" + projectId + ":changed");
		change.make();
		assertThat(redis.opsForValue().get("project:" + projectId + ":changed")).isNotNull().isNotEqualTo(before);
	}

	@Test
	void nameStatusAndAccessAreNeverCached() throws Exception {
		TestUser employee = createUser(Role.EMPLOYEE);
		addMember(pm, projectId, employee, "MEMBER");
		read(employee).andExpect(status().isOk());

		jdbc.update("UPDATE projects SET name = 'Changed directly', status = 'COMPLETED' WHERE id = ?", projectId);
		read(employee).andExpect(jsonPath("$.name").value("Changed directly")).andExpect(jsonPath("$.status").value("COMPLETED"))
				.andExpect(jsonPath("$.canManage").value(false));
		read(pm).andExpect(jsonPath("$.canManage").value(true));

		jdbc.update("DELETE FROM project_members WHERE project_id = ? AND user_id = ?", projectId, employee.getId());
		read(employee).andExpect(status().isNotFound());
	}

	/**
	 * A member is added after the request has read the project, but before it counts the members. With MySQL's default
	 * isolation level the count would come from the snapshot of the first query and be stored as the state after the change.
	 */
	@Test
	void aChangeInTheMiddleOfAReadIsNotLost() throws Exception {
		AtomicBoolean once = new AtomicBoolean(true);
		doAnswer(call -> {
			Object result = call.callRealMethod();
			if (once.getAndSet(false)) {
				CompletableFuture.runAsync(() -> { // another connection, as another request would use
					insertMemberBehindTheScenes();
					cache.projectChanged(projectId);
				}).join();
			}
			return result;
		}).when(access).view(eq(projectId), any(CurrentUser.class));

		read(pm).andExpect(status().isOk());

		assertThat(once).isFalse();
		assertMembers(2);
	}
}
