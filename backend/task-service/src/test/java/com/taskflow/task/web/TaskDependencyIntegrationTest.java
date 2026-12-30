package com.taskflow.task.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import com.taskflow.common.security.Role;
import com.taskflow.support.AtTheSameTime;
import com.taskflow.testsupport.TestUser;

/** A task that waits for others: who may say so, no circles, and no finishing before its turn. */
class TaskDependencyIntegrationTest extends TaskTestSupport {

	private TestUser pm;
	private TestUser employee;
	private long projectId;
	private long design;
	private long build;

	@BeforeEach
	void seed() throws Exception {
		pm = createUser(Role.PROJECT_MANAGER);
		employee = createUser(Role.EMPLOYEE);
		projectId = createProject(pm, "Launch");
		addMember(pm, projectId, employee, "MEMBER");
		design = createTask(pm, projectId, "Design", "");
		build = createTask(pm, projectId, "Build", assignee(employee));
	}

	private ResultActions waitFor(TestUser user, long task, long predecessor) throws Exception {
		return mvc.perform(as(user, post("/api/tasks/" + task + "/dependencies"),
				"{\"predecessorTaskId\":" + predecessor + "}"));
	}

	private ResultActions setStatus(TestUser user, long task, String status, String extraJson) throws Exception {
		return mvc.perform(as(user, patch("/api/tasks/" + task + "/status"), "{\"status\":\"" + status + "\"" + extraJson + "}"));
	}

	@Test
	void bothSidesShowTheDependencyAndItCanBeRemoved() throws Exception {
		waitFor(pm, build, design).andExpect(status().isCreated())
				.andExpect(jsonPath("$.waitsFor.length()").value(1))
				.andExpect(jsonPath("$.waitsFor[0].id").value(design))
				.andExpect(jsonPath("$.waitsFor[0].title").value("Design"))
				.andExpect(jsonPath("$.waitsFor[0].status").value("TODO"));
		mvc.perform(as(employee, get("/api/tasks/" + design + "/dependencies")))
				.andExpect(jsonPath("$.waitsFor.length()").value(0))
				.andExpect(jsonPath("$.neededBy[0].id").value(build))
				.andExpect(jsonPath("$.neededBy[0].assignee.fullName").value(employee.getFullName()));
		mvc.perform(as(employee, get("/api/tasks/" + build))).andExpect(jsonPath("$.openDependencies").value(1));

		mvc.perform(as(pm, delete("/api/tasks/" + build + "/dependencies/" + design))).andExpect(status().isNoContent());
		mvc.perform(as(pm, delete("/api/tasks/" + build + "/dependencies/" + design))).andExpect(status().isNotFound());
		mvc.perform(as(pm, get("/api/tasks/" + build + "/dependencies"))).andExpect(jsonPath("$.waitsFor.length()").value(0));
		mvc.perform(as(pm, get("/api/tasks/" + build + "/history")))
				.andExpect(jsonPath("$[1].type").value("DEPENDENCY_ADDED"))
				.andExpect(jsonPath("$[1].newValue").value("Design"))
				.andExpect(jsonPath("$[2].type").value("DEPENDENCY_REMOVED"))
				.andExpect(jsonPath("$[2].oldValue").value("Design"));
	}

	@Test
	void aWaitingTaskCannotBeDoneBeforeItsTurn() throws Exception {
		long review = createTask(pm, projectId, "Review", "");
		waitFor(pm, build, design).andExpect(status().isCreated());
		waitFor(pm, build, review).andExpect(status().isCreated());

		setStatus(employee, build, "IN_PROGRESS", "").andExpect(status().isOk());
		setStatus(employee, build, "DONE", "").andExpect(status().isConflict())
				.andExpect(jsonPath("$.error").value("WAITING_FOR_TASKS"))
				.andExpect(jsonPath("$.message").value("This task cannot be done yet: it waits for “Design” and 1 more."));
		// Neither by editing the whole task, nor by an employee who says to ignore it.
		mvc.perform(as(pm, put("/api/tasks/" + build), "{\"title\":\"Build\",\"status\":\"DONE\",\"priority\":\"LOW\"}"))
				.andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("WAITING_FOR_TASKS"));
		setStatus(employee, build, "DONE", ",\"overrideDependencies\":true").andExpect(status().isForbidden());
		mvc.perform(as(pm, get("/api/tasks/" + build))).andExpect(jsonPath("$.status").value("IN_PROGRESS"))
				.andExpect(jsonPath("$.priority").value("MEDIUM"));

		setStatus(pm, design, "DONE", "").andExpect(status().isOk());
		setStatus(pm, review, "DONE", "").andExpect(status().isOk());
		setStatus(employee, build, "DONE", "").andExpect(status().isOk())
				.andExpect(jsonPath("$.openDependencies").value(0));
	}

	@Test
	void aManagerCanFinishItAnywayAndThatIsRecorded() throws Exception {
		waitFor(pm, build, design).andExpect(status().isCreated());
		setStatus(pm, build, "DONE", ",\"overrideDependencies\":true").andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("DONE"));
		mvc.perform(as(pm, get("/api/tasks/" + build + "/history")))
				.andExpect(jsonPath("$[*].type",
						contains("CREATED", "DEPENDENCY_ADDED", "DEPENDENCY_OVERRIDDEN", "STATUS_CHANGED")))
				.andExpect(jsonPath("$[2].newValue").value("Design"))
				.andExpect(jsonPath("$[2].actor.id").value(pm.getId()));
	}

	@Test
	void aDeletedTaskHoldsNobodyUp() throws Exception {
		waitFor(pm, build, design).andExpect(status().isCreated());
		mvc.perform(as(pm, delete("/api/tasks/" + design))).andExpect(status().isNoContent());
		mvc.perform(as(pm, get("/api/tasks/" + build + "/dependencies"))).andExpect(jsonPath("$.waitsFor.length()").value(0));
		setStatus(employee, build, "DONE", "").andExpect(status().isOk());
	}

	@Test
	void circlesAreRefusedAlsoThroughOtherTasks() throws Exception {
		long test = createTask(pm, projectId, "Test", "");
		waitFor(pm, build, design).andExpect(status().isCreated());
		waitFor(pm, test, build).andExpect(status().isCreated());

		waitFor(pm, design, build).andExpect(status().isConflict());
		waitFor(pm, design, test).andExpect(status().isConflict())
				.andExpect(jsonPath("$.message", containsString("“Test” already waits for this task")));
		waitFor(pm, test, design).andExpect(status().isCreated()); // a shortcut is no circle
		waitFor(pm, build, build).andExpect(status().isBadRequest());
		waitFor(pm, build, design).andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value("This task already waits for “Design”."));
	}

	@Test
	void onlyTasksOfTheSameProjectAndOnlyBeforeTheTaskIsDone() throws Exception {
		long elsewhere = createTask(pm, createProject(pm, "Other"), "Elsewhere", "");
		waitFor(pm, build, elsewhere).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("Choose a task of the same project."));
		waitFor(pm, build, 999_999_999).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("Choose a task of the same project."));
		mvc.perform(as(pm, post("/api/tasks/" + build + "/dependencies"), "{}")).andExpect(status().isBadRequest());
		setStatus(pm, build, "DONE", "").andExpect(status().isOk());
		waitFor(pm, build, design).andExpect(status().isConflict());
	}

	@Test
	void membersLookManagersChangeOutsidersSeeNothing() throws Exception {
		TestUser outsider = createUser(Role.PROJECT_MANAGER);
		waitFor(employee, build, design).andExpect(status().isForbidden());
		waitFor(outsider, build, design).andExpect(status().isNotFound());
		waitFor(pm, build, design).andExpect(status().isCreated());
		mvc.perform(as(employee, delete("/api/tasks/" + build + "/dependencies/" + design))).andExpect(status().isForbidden());
		mvc.perform(as(outsider, delete("/api/tasks/" + build + "/dependencies/" + design))).andExpect(status().isNotFound());
		mvc.perform(as(outsider, get("/api/tasks/" + build + "/dependencies"))).andExpect(status().isNotFound());
		mvc.perform(get("/api/tasks/" + build + "/dependencies")).andExpect(status().isUnauthorized());

		projects.archive(projectId);
		waitFor(pm, design, build).andExpect(status().isConflict());
		mvc.perform(as(pm, delete("/api/tasks/" + build + "/dependencies/" + design))).andExpect(status().isConflict());
	}

	/** Four tasks, two halves of a circle that share no task: only a lock on the whole project can stop this. */
	@Test
	void twoPeopleCannotCloseACircleTogether() throws Exception {
		for (int round = 0; round < 8; round++) {
			long a = createTask(pm, projectId, "A", "");
			long b = createTask(pm, projectId, "B", "");
			long c = createTask(pm, projectId, "C", "");
			long d = createTask(pm, projectId, "D", "");
			waitFor(pm, c, b).andExpect(status().isCreated());
			waitFor(pm, a, d).andExpect(status().isCreated());
			List<Integer> answers = AtTheSameTime.run(
					() -> waitFor(pm, b, a).andReturn().getResponse().getStatus(),
					() -> waitFor(pm, d, c).andReturn().getResponse().getStatus());
			assertThat(answers).as("round %s", round).containsExactlyInAnyOrder(201, 409);
		}
	}

	@Test
	void finishingAndAddingADependencyAtTheSameMomentNeverBothSucceed() throws Exception {
		for (int round = 0; round < 8; round++) {
			long task = createTask(pm, projectId, "Race", assignee(employee));
			List<Integer> answers = AtTheSameTime.run(
					() -> setStatus(employee, task, "DONE", "").andReturn().getResponse().getStatus(),
					() -> waitFor(pm, task, design).andReturn().getResponse().getStatus());
			assertThat(answers).as("round %s", round).isIn(List.of(200, 409), List.of(409, 201));
		}
	}
}
