package com.taskflow.task.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Arrays;
import java.util.List;
import java.util.stream.LongStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import com.taskflow.common.security.Role;
import com.taskflow.task.api.TaskNotificationEvent;
import com.taskflow.task.api.TaskNotificationEvent.Kind;
import com.taskflow.testsupport.TestUser;

/** Moving several tasks to one person: all or none. */
class TaskReassignIntegrationTest extends TaskTestSupport {

	private TestUser pm;
	private TestUser busy;
	private TestUser free;
	private long projectId;
	private long first;
	private long second;

	@BeforeEach
	void seed() throws Exception {
		pm = createUser(Role.PROJECT_MANAGER);
		busy = createUser(Role.EMPLOYEE);
		free = createUser(Role.EMPLOYEE);
		projectId = createProject(pm, "Balance");
		addMember(pm, projectId, busy, "MEMBER");
		addMember(pm, projectId, free, "MEMBER");
		first = createTask(pm, projectId, "First", assignee(busy));
		second = createTask(pm, projectId, "Second", assignee(busy));
	}

	private ResultActions reassign(TestUser actor, TestUser to, long... taskIds) throws Exception {
		return mvc.perform(as(actor, post("/api/tasks/reassign"),
				"{\"taskIds\":" + Arrays.toString(taskIds) + ",\"assigneeUserId\":" + to.getId() + "}"));
	}

	private void assertNothingMoved() {
		assertThat(jdbc.queryForList("SELECT assignee_user_id FROM tasks WHERE id IN (?, ?)", Long.class, first, second))
				.containsOnly(busy.getId());
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM task_history WHERE type = 'ASSIGNEE_CHANGED' AND task_id IN (?, ?)",
				Integer.class, first, second)).isZero();
	}

	@Test
	void aManagerMovesTasksAndEverybodyHearsOfIt() throws Exception {
		long own = createTask(pm, projectId, "Already theirs", assignee(free));
		reassign(pm, free, second, first, own, first).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(3))
				.andExpect(jsonPath("$[0].id").value(first)).andExpect(jsonPath("$[0].assignee.id").value(free.getId()))
				.andExpect(jsonPath("$[1].assignee.id").value(free.getId())).andExpect(jsonPath("$[0].version").value(1));

		for (long id : List.of(first, second)) {
			assertThat(jdbc.queryForList("SELECT CONCAT(actor_user_id, ':', old_value, '>', new_value) FROM task_history "
					+ "WHERE task_id = ? AND type = 'ASSIGNEE_CHANGED'", String.class, id))
					.containsExactly(pm.getId() + ":" + busy.getId() + ">" + free.getId());
			assertThat(notificationService.awaitTaskEvents(id, 3)).extracting(TaskNotificationEvent::kind)
					.containsExactly(Kind.ASSIGNED, Kind.ASSIGNED, Kind.UNASSIGNED);
		}
		// Nothing changed for the third task.
		assertThat(jdbc.queryForObject("SELECT version FROM tasks WHERE id = ?", Long.class, own)).isZero();
	}

	@Test
	void onlyManagersOfEveryProjectMoveTasks() throws Exception {
		TestUser otherPm = createUser(Role.PROJECT_MANAGER);
		long elsewhere = createTask(otherPm, createProject(otherPm, "Elsewhere"), "Hidden", "");
		reassign(busy, free, first).andExpect(status().isForbidden());
		reassign(otherPm, free, first).andExpect(status().isNotFound());
		// One task of another team spoils the whole request, and does not say that it exists.
		reassign(pm, free, first, elsewhere).andExpect(status().isNotFound());
		reassign(pm, free, first, 999_999_999).andExpect(status().isNotFound());
		addMember(otherPm, projectId, otherPm, "MEMBER");
		reassign(otherPm, free, first).andExpect(status().isForbidden());
		assertNothingMoved();
	}

	@Test
	void theNewAssigneeIsAnActiveMemberOfEachProject() throws Exception {
		TestUser inactive = createUser(Role.EMPLOYEE, false);
		addMember(pm, projectId, inactive, "MEMBER");
		reassign(pm, inactive, first).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("That user does not exist or has been deactivated."));
		reassign(pm, createUser(Role.EMPLOYEE), first).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("The new assignee must be a member of: Balance."));

		long other = createProject(pm, "Second project");
		long there = createTask(pm, other, "There", "");
		reassign(pm, free, first, there).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("The new assignee must be a member of: Second project."));
		assertNothingMoved();
		addMember(pm, other, free, "MEMBER");
		reassign(pm, free, first, there).andExpect(status().isOk());
	}

	@Test
	void finishedTasksAndArchivedProjectsStayAsTheyAre() throws Exception {
		long done = createTask(pm, projectId, "Done", assignee(busy) + ",\"status\":\"DONE\"");
		reassign(pm, free, first, done).andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value("“Done” is finished. Reload the list and try again."));
		projects.archive(projectId);
		reassign(pm, free, first).andExpect(status().isConflict());
		assertNothingMoved();
	}

	@Test
	void theRequestIsChecked() throws Exception {
		reassign(pm, free).andExpect(status().isBadRequest());
		reassign(pm, free, LongStream.rangeClosed(1, 51).toArray()).andExpect(status().isBadRequest());
		mvc.perform(as(pm, post("/api/tasks/reassign"), "{\"taskIds\":[" + first + "]}")).andExpect(status().isBadRequest());
		mvc.perform(as(pm, post("/api/tasks/reassign"), "{\"taskIds\":[null],\"assigneeUserId\":1}")).andExpect(status().isBadRequest());
	}

	@Test
	void theOpenFilterLeavesFinishedTasksOut() throws Exception {
		createTask(pm, projectId, "Done", assignee(busy) + ",\"status\":\"DONE\"");
		String mine = "/api/tasks?assignee=" + busy.getId();
		mvc.perform(as(pm, get(mine))).andExpect(jsonPath("$.totalElements").value(3));
		mvc.perform(as(pm, get(mine + "&open=true"))).andExpect(jsonPath("$.totalElements").value(2));
	}
}
