package com.taskflow.notification.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.taskflow.auth.entity.User;
import com.taskflow.common.security.Role;
import com.taskflow.notification.service.DueSoonReminderService;
import com.taskflow.task.web.TaskTestSupport;

/** FR-08: who is notified about task events, and read/unread handling of one's own notifications. */
class NotificationIntegrationTest extends TaskTestSupport {

	@Autowired
	private DueSoonReminderService reminders;

	private User pm;
	private User employee;
	private User colleague;
	private long projectId;

	@BeforeEach
	void seed() throws Exception {
		pm = createUser(Role.PROJECT_MANAGER);
		employee = createUser(Role.EMPLOYEE);
		colleague = createUser(Role.EMPLOYEE);
		projectId = createProject(pm, "Notify");
		addMember(pm, projectId, employee, "MEMBER");
		addMember(pm, projectId, colleague, "MEMBER");
	}

	private long unread(User user) {
		return jdbc.queryForObject("SELECT COUNT(*) FROM notifications WHERE recipient_user_id = ? AND is_read = FALSE",
				Long.class, user.getId());
	}

	private long total(User user) {
		return jdbc.queryForObject("SELECT COUNT(*) FROM notifications WHERE recipient_user_id = ?", Long.class,
				user.getId());
	}

	@Test
	void assigningNotifiesTheAssigneeButNotTheActor() throws Exception {
		long taskId = createTask(pm, projectId, "Write report", assignee(employee));

		mvc.perform(as(employee, get("/api/notifications")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(1))
				.andExpect(jsonPath("$.content[0].type").value("TASK_ASSIGNED"))
				.andExpect(jsonPath("$.content[0].referenceType").value("TASK"))
				.andExpect(jsonPath("$.content[0].referenceId").value(taskId))
				.andExpect(jsonPath("$.content[0].read").value(false))
				.andExpect(jsonPath("$.content[0].message").value(containsString("“Write report”")));
		assertThat(total(pm)).isZero();
		assertThat(total(colleague)).isZero();
	}

	@Test
	void statusChangesAndCommentsReachAssigneeAndReporter() throws Exception {
		long taskId = createTask(pm, projectId, "Fix bug", assignee(employee));

		mvc.perform(as(employee, patch("/api/tasks/" + taskId + "/status"), "{\"status\":\"IN_PROGRESS\"}"))
				.andExpect(status().isOk());
		mvc.perform(as(pm, get("/api/notifications")))
				.andExpect(jsonPath("$.totalElements").value(1))
				.andExpect(jsonPath("$.content[0].type").value("TASK_STATUS_CHANGED"))
				.andExpect(jsonPath("$.content[0].message").value(containsString("from To do to In progress")));
		assertThat(total(employee)).isEqualTo(1); // only the assignment, not their own status change

		mvc.perform(as(pm, post("/api/tasks/" + taskId + "/comments"), "{\"body\":\"Please add a test.\"}"))
				.andExpect(status().isCreated());
		mvc.perform(as(employee, get("/api/notifications")))
				.andExpect(jsonPath("$.content[0].type").value("TASK_COMMENTED"))
				.andExpect(jsonPath("$.content[0].message").value(containsString("Please add a test.")));
		assertThat(total(pm)).isEqualTo(1);
	}

	@Test
	void reassigningNotifiesOldAndNewAssignee() throws Exception {
		long taskId = createTask(pm, projectId, "Move me", assignee(employee));

		mvc.perform(as(pm, put("/api/tasks/" + taskId), "{\"title\":\"Move me\",\"assigneeUserId\":" + colleague.getId()
				+ ",\"status\":\"TODO\",\"priority\":\"HIGH\"}")).andExpect(status().isOk());

		mvc.perform(as(employee, get("/api/notifications")))
				.andExpect(jsonPath("$.content[0].type").value("TASK_UNASSIGNED"));
		mvc.perform(as(colleague, get("/api/notifications")))
				.andExpect(jsonPath("$.totalElements").value(1))
				.andExpect(jsonPath("$.content[0].type").value("TASK_ASSIGNED"));

		// An edit without reassignment tells the current assignee what changed.
		mvc.perform(as(pm, put("/api/tasks/" + taskId), "{\"title\":\"Move me\",\"assigneeUserId\":" + colleague.getId()
				+ ",\"status\":\"TODO\",\"priority\":\"LOW\"}")).andExpect(status().isOk());
		mvc.perform(as(colleague, get("/api/notifications")))
				.andExpect(jsonPath("$.content[0].type").value("TASK_UPDATED"))
				.andExpect(jsonPath("$.content[0].message").value(containsString("changed the priority of")));
	}

	@Test
	void usersReadOnlyTheirOwnNotifications() throws Exception {
		createTask(pm, projectId, "One", assignee(employee));
		createTask(pm, projectId, "Two", assignee(employee));
		long id = jdbc.queryForObject("SELECT MIN(id) FROM notifications WHERE recipient_user_id = ?", Long.class,
				employee.getId());

		mvc.perform(as(colleague, patch("/api/notifications/" + id + "/read"))).andExpect(status().isNotFound());
		mvc.perform(as(pm, patch("/api/notifications/" + id + "/read"))).andExpect(status().isNotFound());
		assertThat(unread(employee)).isEqualTo(2);

		mvc.perform(as(employee, get("/api/notifications/unread-count"))).andExpect(jsonPath("$.count").value(2));
		mvc.perform(as(employee, patch("/api/notifications/" + id + "/read")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.read").value(true));
		mvc.perform(as(employee, patch("/api/notifications/" + id + "/read"))).andExpect(status().isOk());
		mvc.perform(as(employee, get("/api/notifications/unread-count"))).andExpect(jsonPath("$.count").value(1));
		mvc.perform(as(employee, get("/api/notifications").param("unread", "true")))
				.andExpect(jsonPath("$.totalElements").value(1));

		mvc.perform(as(employee, post("/api/notifications/read-all")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.updated").value(1));
		assertThat(unread(employee)).isZero();
	}

	@Test
	void notificationsAreNewestFirstAndPaged() throws Exception {
		createTask(pm, projectId, "First", assignee(employee));
		createTask(pm, projectId, "Second", assignee(employee));
		mvc.perform(as(employee, get("/api/notifications").param("size", "1")))
				.andExpect(jsonPath("$.totalElements").value(2))
				.andExpect(jsonPath("$.totalPages").value(2))
				.andExpect(jsonPath("$.content[0].message").value(containsString("“Second”")));
		mvc.perform(as(employee, get("/api/notifications").param("size", "500"))).andExpect(status().isBadRequest());
	}

	@Test
	void dueSoonReminderIsSentOncePerDueTime() throws Exception {
		String soon = Instant.now().plus(3, ChronoUnit.HOURS).toString();
		long taskId = createTask(pm, projectId, "Due soon", assignee(employee) + ",\"dueAt\":\"" + soon + "\"");
		String later = Instant.now().plus(3, ChronoUnit.DAYS).toString();
		createTask(pm, projectId, "Due later", assignee(employee) + ",\"dueAt\":\"" + later + "\"");

		reminders.sendDueSoonReminders();
		reminders.sendDueSoonReminders();

		Long reminded = jdbc.queryForObject("SELECT COUNT(*) FROM notifications WHERE recipient_user_id = ?"
				+ " AND type = 'TASK_DUE_SOON'", Long.class, employee.getId());
		assertThat(reminded).isEqualTo(1);
		mvc.perform(as(employee, get("/api/notifications")))
				.andExpect(jsonPath("$.content[0].type").value("TASK_DUE_SOON"))
				.andExpect(jsonPath("$.content[0].referenceId").value(taskId));
	}

	@Test
	void noDueSoonReminderForTasksInArchivedProjects() throws Exception {
		long archived = createProject(pm, "Archived soon");
		addMember(pm, archived, employee, "MEMBER");
		String soon = Instant.now().plus(2, ChronoUnit.HOURS).toString();
		createTask(pm, archived, "Frozen", assignee(employee) + ",\"dueAt\":\"" + soon + "\"");
		mvc.perform(as(pm, delete("/api/projects/" + archived))).andExpect(status().is2xxSuccessful());

		reminders.sendDueSoonReminders();

		Long reminded = jdbc.queryForObject("SELECT COUNT(*) FROM notifications WHERE recipient_user_id = ?"
				+ " AND type = 'TASK_DUE_SOON'", Long.class, employee.getId());
		assertThat(reminded).isZero();
	}

	@Test
	void inactiveUsersAreNotNotified() throws Exception {
		long taskId = createTask(pm, projectId, "Quiet", assignee(employee));
		jdbc.update("UPDATE users SET active = FALSE WHERE id = ?", employee.getId());
		mvc.perform(as(pm, post("/api/tasks/" + taskId + "/comments"), "{\"body\":\"Anyone?\"}"))
				.andExpect(status().isCreated());
		assertThat(total(employee)).isEqualTo(1); // just the assignment from before deactivation
	}

	@Test
	void usersChooseWhichOptionalTypesTheyReceive() throws Exception {
		mvc.perform(as(employee, get("/api/notifications/preferences")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(6))
				.andExpect(jsonPath("$[0].type").value("TASK_ASSIGNED"))
				.andExpect(jsonPath("$[0].optional").value(false))
				.andExpect(jsonPath("$[?(@.enabled == false)]").isEmpty());

		mvc.perform(as(employee, put("/api/notifications/preferences"),
				"{\"preferences\":[{\"type\":\"TASK_COMMENTED\",\"enabled\":false},{\"type\":\"TASK_DUE_SOON\",\"enabled\":false}]}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[?(@.type == 'TASK_COMMENTED')].enabled").value(false))
				.andExpect(jsonPath("$[?(@.type == 'TASK_STATUS_CHANGED')].enabled").value(true));
		// Saving the same choice again is harmless.
		mvc.perform(as(employee, put("/api/notifications/preferences"),
				"{\"preferences\":[{\"type\":\"TASK_COMMENTED\",\"enabled\":false}]}")).andExpect(status().isOk());

		String soon = Instant.now().plus(1, ChronoUnit.HOURS).toString();
		long taskId = createTask(pm, projectId, "Muted", assignee(employee) + ",\"dueAt\":\"" + soon + "\"");
		mvc.perform(as(pm, post("/api/tasks/" + taskId + "/comments"), "{\"body\":\"Hello\"}")).andExpect(status().isCreated());
		reminders.sendDueSoonReminders();
		// Only the always-on assignment arrives; the comment and due-soon reminder are muted.
		assertThat(total(employee)).isEqualTo(1);

		// Switching comments back on works, and the other user's settings are untouched.
		mvc.perform(as(employee, put("/api/notifications/preferences"),
				"{\"preferences\":[{\"type\":\"TASK_COMMENTED\",\"enabled\":true}]}")).andExpect(status().isOk());
		mvc.perform(as(pm, post("/api/tasks/" + taskId + "/comments"), "{\"body\":\"Again\"}")).andExpect(status().isCreated());
		assertThat(total(employee)).isEqualTo(2);
		mvc.perform(as(colleague, get("/api/notifications/preferences")))
				.andExpect(jsonPath("$[?(@.enabled == false)]").isEmpty());
	}

	@Test
	void assignmentNotificationsCannotBeSwitchedOff() throws Exception {
		mvc.perform(as(employee, put("/api/notifications/preferences"),
				"{\"preferences\":[{\"type\":\"TASK_ASSIGNED\",\"enabled\":false}]}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("Assignment notifications cannot be switched off."));
		mvc.perform(as(employee, put("/api/notifications/preferences"),
				"{\"preferences\":[{\"type\":\"NOT_A_TYPE\",\"enabled\":false}]}"))
				.andExpect(status().isBadRequest());
	}

	@Test
	void requiresAuthentication() throws Exception {
		mvc.perform(get("/api/notifications")).andExpect(status().isUnauthorized());
		mvc.perform(get("/api/notifications/unread-count")).andExpect(status().isUnauthorized());
	}
}
