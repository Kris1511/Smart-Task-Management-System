package com.taskflow.notification.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.taskflow.common.error.Exceptions.ServiceUnavailableException;
import com.taskflow.common.jobs.Jobs;
import com.taskflow.common.security.Role;
import com.taskflow.notification.service.DueSoonReminderScheduler;
import com.taskflow.notification.service.DueSoonReminderService;
import com.taskflow.support.IntegrationTestSupport;
import com.taskflow.task.api.DueTask;
import com.taskflow.task.api.TaskNotificationEvent;
import com.taskflow.task.api.TaskNotificationEvent.Kind;
import com.taskflow.testsupport.TestUser;

/** FR-08: who is notified about task events, and read/unread handling of one's own notifications. */
class NotificationIntegrationTest extends IntegrationTestSupport {

	@Autowired
	private DueSoonReminderService reminders;

	@Autowired
	private Jobs jobs;

	private TestUser pm;
	private TestUser employee;
	private TestUser colleague;
	private long taskId;

	@BeforeEach
	void seed() {
		pm = createUser(Role.PROJECT_MANAGER);
		employee = createUser(Role.EMPLOYEE);
		colleague = createUser(Role.EMPLOYEE);
		taskId = newTaskId();
	}

	private long unread(TestUser user) {
		return jdbc.queryForObject("SELECT COUNT(*) FROM notifications WHERE recipient_user_id = ? AND is_read = FALSE",
				Long.class, user.getId());
	}

	private long total(TestUser user) {
		return jdbc.queryForObject("SELECT COUNT(*) FROM notifications WHERE recipient_user_id = ?", Long.class,
				user.getId());
	}

	private long dueSoonReminders(TestUser user) {
		return jdbc.queryForObject("SELECT COUNT(*) FROM notifications WHERE recipient_user_id = ?"
				+ " AND type = 'TASK_DUE_SOON'", Long.class, user.getId());
	}

	@Test
	void assigningNotifiesTheAssigneeButNotTheActor() throws Exception {
		send(assigned(taskId, "Write report", pm, employee));

		mvc.perform(as(employee, get("/api/notifications")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(1))
				.andExpect(jsonPath("$.content[0].type").value("TASK_ASSIGNED"))
				.andExpect(jsonPath("$.content[0].referenceType").value("TASK"))
				.andExpect(jsonPath("$.content[0].referenceId").value(taskId))
				.andExpect(jsonPath("$.content[0].read").value(false))
				.andExpect(jsonPath("$.content[0].message").value(pm.getFullName() + " assigned you “Write report”."));
		assertThat(total(pm)).isZero();
		assertThat(total(colleague)).isZero();

		// Taking a task oneself is not news.
		send(assigned(newTaskId(), "Mine", employee, employee));
		assertThat(total(employee)).isEqualTo(1);
	}

	@Test
	void statusChangesAndCommentsReachAssigneeAndReporter() throws Exception {
		send(assigned(taskId, "Fix bug", pm, employee));
		send(new TaskNotificationEvent(Kind.STATUS_CHANGED, taskId, "Fix bug", employee.getId(), employee.getId(), null,
				pm.getId(), "TODO", "IN_PROGRESS", List.of()));
		mvc.perform(as(pm, get("/api/notifications")))
				.andExpect(jsonPath("$.totalElements").value(1))
				.andExpect(jsonPath("$.content[0].type").value("TASK_STATUS_CHANGED"))
				.andExpect(jsonPath("$.content[0].message").value(containsString("from To do to In progress")));
		assertThat(total(employee)).isEqualTo(1); // only the assignment, not their own status change

		send(commented(taskId, "Fix bug", pm, employee, pm, "Please add a test."));
		mvc.perform(as(employee, get("/api/notifications")))
				.andExpect(jsonPath("$.content[0].type").value("TASK_COMMENTED"))
				.andExpect(jsonPath("$.content[0].message").value(containsString("Please add a test.")));
		assertThat(total(pm)).isEqualTo(1);

		// Someone else's comment reaches both of them.
		send(commented(taskId, "Fix bug", colleague, employee, pm, "Me too."));
		assertThat(total(pm)).isEqualTo(2);
		assertThat(total(employee)).isEqualTo(3);
		assertThat(total(colleague)).isZero();
	}

	@Test
	void reassigningNotifiesOldAndNewAssignee() throws Exception {
		send(new TaskNotificationEvent(Kind.ASSIGNED, taskId, "Move me", pm.getId(), colleague.getId(), employee.getId(),
				pm.getId(), null, null, List.of()));
		send(new TaskNotificationEvent(Kind.UNASSIGNED, taskId, "Move me", pm.getId(), colleague.getId(), employee.getId(),
				pm.getId(), null, null, List.of()));

		mvc.perform(as(employee, get("/api/notifications")))
				.andExpect(jsonPath("$.totalElements").value(1))
				.andExpect(jsonPath("$.content[0].type").value("TASK_UNASSIGNED"));
		mvc.perform(as(colleague, get("/api/notifications")))
				.andExpect(jsonPath("$.totalElements").value(1))
				.andExpect(jsonPath("$.content[0].type").value("TASK_ASSIGNED"));

		// An edit without reassignment tells the current assignee what changed.
		send(new TaskNotificationEvent(Kind.UPDATED, taskId, "Move me", pm.getId(), colleague.getId(), null, pm.getId(),
				null, null, List.of("priority")));
		mvc.perform(as(colleague, get("/api/notifications")))
				.andExpect(jsonPath("$.content[0].type").value("TASK_UPDATED"))
				.andExpect(jsonPath("$.content[0].message").value(containsString("changed the priority of")));
		assertThat(total(employee)).isEqualTo(1);
	}

	@Test
	void usersReadOnlyTheirOwnNotifications() throws Exception {
		send(assigned(taskId, "One", pm, employee));
		send(assigned(newTaskId(), "Two", pm, employee));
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
	void aNotificationCanBeMarkedAsUnreadAgain() throws Exception {
		send(assigned(taskId, "One", pm, employee));
		long id = jdbc.queryForObject("SELECT id FROM notifications WHERE recipient_user_id = ?", Long.class, employee.getId());
		mvc.perform(as(employee, patch("/api/notifications/" + id + "/read"))).andExpect(status().isOk());

		mvc.perform(as(colleague, patch("/api/notifications/" + id + "/unread"))).andExpect(status().isNotFound());
		assertThat(unread(employee)).isZero();
		for (int i = 0; i < 2; i++) { // the second time changes nothing
			mvc.perform(as(employee, patch("/api/notifications/" + id + "/unread")))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.read").value(false));
		}
		assertThat(unread(employee)).isEqualTo(1);
	}

	@Test
	void aNewPriorityHasItsOwnNotification() throws Exception {
		send(new TaskNotificationEvent(Kind.PRIORITY_CHANGED, taskId, "Fix bug", pm.getId(), employee.getId(), null, pm.getId(),
				"LOW", "URGENT", List.of()));
		mvc.perform(as(employee, get("/api/notifications")))
				.andExpect(jsonPath("$.totalElements").value(1))
				.andExpect(jsonPath("$.content[0].type").value("TASK_PRIORITY_CHANGED"))
				.andExpect(jsonPath("$.content[0].message")
						.value(pm.getFullName() + " changed the priority of “Fix bug” from Low to Urgent."));
	}

	@Test
	void mentionedPeopleGetOneNotificationAndNotTheOneAboutTheComment() throws Exception {
		// The colleague comments and mentions the assignee, a person without a part in the task, and themselves.
		TestUser guest = createUser(Role.EMPLOYEE);
		send(new TaskNotificationEvent(Kind.COMMENTED, taskId, "Fix bug", colleague.getId(), employee.getId(), null, pm.getId(),
				null, "@A and @B, please look.", List.of(), List.of(employee.getId(), guest.getId(), colleague.getId())));

		for (TestUser mentioned : List.of(employee, guest)) {
			mvc.perform(as(mentioned, get("/api/notifications")))
					.andExpect(jsonPath("$.totalElements").value(1))
					.andExpect(jsonPath("$.content[0].type").value("TASK_MENTIONED"))
					.andExpect(jsonPath("$.content[0].message").value(
							colleague.getFullName() + " mentioned you on “Fix bug”: “@A and @B, please look.”"));
		}
		mvc.perform(as(pm, get("/api/notifications")))
				.andExpect(jsonPath("$.totalElements").value(1))
				.andExpect(jsonPath("$.content[0].type").value("TASK_COMMENTED"));
		assertThat(total(colleague)).isZero();

		// Added to the comment later: only the person who was added hears of it.
		TestUser added = createUser(Role.EMPLOYEE);
		send(new TaskNotificationEvent(Kind.MENTIONED, taskId, "Fix bug", colleague.getId(), employee.getId(), null, pm.getId(),
				null, "@C too.", List.of(), List.of(added.getId())));
		assertThat(total(added)).isEqualTo(1);
		assertThat(total(employee)).isEqualTo(1);
		assertThat(total(pm)).isEqualTo(1);
	}

	@Test
	void anOverdueTaskIsReportedOnceAndNotForDaysPast() throws Exception {
		dueTasks.put(new DueTask(taskId, "Late", employee.getId(), Instant.now().minus(1, ChronoUnit.HOURS)));
		dueTasks.put(new DueTask(newTaskId(), "Long ago", employee.getId(), Instant.now().minus(6, ChronoUnit.DAYS)));

		reminders.sendOverdueNotices();
		reminders.sendOverdueNotices();

		mvc.perform(as(employee, get("/api/notifications")))
				.andExpect(jsonPath("$.totalElements").value(1))
				.andExpect(jsonPath("$.content[0].type").value("TASK_OVERDUE"))
				.andExpect(jsonPath("$.content[0].message").value("“Late” is overdue."))
				.andExpect(jsonPath("$.content[0].referenceId").value(taskId));
	}

	@Test
	void notificationsAreNewestFirstAndPaged() throws Exception {
		send(assigned(taskId, "First", pm, employee));
		send(assigned(newTaskId(), "Second", pm, employee));
		mvc.perform(as(employee, get("/api/notifications").param("size", "1")))
				.andExpect(jsonPath("$.totalElements").value(2))
				.andExpect(jsonPath("$.totalPages").value(2))
				.andExpect(jsonPath("$.content[0].message").value(containsString("“Second”")));
		mvc.perform(as(employee, get("/api/notifications").param("size", "500"))).andExpect(status().isBadRequest());
	}

	@Test
	void dueSoonReminderIsSentOncePerDueTime() throws Exception {
		dueTasks.put(new DueTask(taskId, "Due soon", employee.getId(), Instant.now().plus(3, ChronoUnit.HOURS)));
		dueTasks.put(new DueTask(newTaskId(), "Due later", employee.getId(), Instant.now().plus(3, ChronoUnit.DAYS)));

		reminders.sendDueSoonReminders();
		reminders.sendDueSoonReminders();

		assertThat(dueSoonReminders(employee)).isEqualTo(1);
		mvc.perform(as(employee, get("/api/notifications")))
				.andExpect(jsonPath("$.content[0].type").value("TASK_DUE_SOON"))
				.andExpect(jsonPath("$.content[0].referenceId").value(taskId));

		// Moving the due time makes it a new deadline.
		dueTasks.put(new DueTask(taskId, "Due soon", employee.getId(), Instant.now().plus(5, ChronoUnit.HOURS)));
		reminders.sendDueSoonReminders();
		reminders.sendDueSoonReminders();
		assertThat(dueSoonReminders(employee)).isEqualTo(2);
	}

	@Test
	void remindersMissedDuringAnOutageAreSentByTheNextRun() {
		dueTasks.put(new DueTask(taskId, "Due soon", employee.getId(), Instant.now().plus(3, ChronoUnit.HOURS)));
		DueSoonReminderScheduler scheduler = new DueSoonReminderScheduler(reminders, jobs);
		try {
			dueTasks.setReachable(false);
			assertThatThrownBy(reminders::sendDueSoonReminders).isInstanceOf(ServiceUnavailableException.class);
			assertThatCode(scheduler::run).doesNotThrowAnyException();
			dueTasks.setReachable(true);
			directory.setReachable(false);
			assertThatCode(scheduler::run).doesNotThrowAnyException();
			assertThat(dueSoonReminders(employee)).isZero();
		}
		finally {
			dueTasks.setReachable(true);
			directory.setReachable(true);
		}
		scheduler.run();
		assertThat(dueSoonReminders(employee)).isEqualTo(1);
	}

	@Test
	void inactiveUsersAreNotNotified() throws Exception {
		send(assigned(taskId, "Quiet", pm, employee));
		employee.setActive(false);
		send(commented(taskId, "Quiet", pm, employee, pm, "Anyone?"));
		dueTasks.put(new DueTask(taskId, "Quiet", employee.getId(), Instant.now().plus(1, ChronoUnit.HOURS)));
		reminders.sendDueSoonReminders();
		assertThat(total(employee)).isEqualTo(1); // just the assignment from before deactivation
	}

	@Test
	void usersChooseWhichOptionalTypesTheyReceive() throws Exception {
		mvc.perform(as(employee, get("/api/notifications/preferences")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(12))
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

		send(assigned(taskId, "Muted", pm, employee));
		send(commented(taskId, "Muted", pm, employee, pm, "Hello"));
		dueTasks.put(new DueTask(taskId, "Muted", employee.getId(), Instant.now().plus(1, ChronoUnit.HOURS)));
		reminders.sendDueSoonReminders();
		// Only the always-on assignment arrives; the comment and due-soon reminder are muted.
		assertThat(total(employee)).isEqualTo(1);

		// Switching comments back on works, and the other user's settings are untouched.
		mvc.perform(as(employee, put("/api/notifications/preferences"),
				"{\"preferences\":[{\"type\":\"TASK_COMMENTED\",\"enabled\":true}]}")).andExpect(status().isOk());
		send(commented(taskId, "Muted", pm, employee, pm, "Again"));
		assertThat(total(employee)).isEqualTo(2);
		mvc.perform(as(colleague, get("/api/notifications/preferences")))
				.andExpect(jsonPath("$[?(@.enabled == false)]").isEmpty());
	}

	@Test
	void assignmentNotificationsCannotBeSwitchedOff() throws Exception {
		mvc.perform(as(employee, put("/api/notifications/preferences"),
				"{\"preferences\":[{\"type\":\"TASK_ASSIGNED\",\"enabled\":false}]}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("Notifications about assignments and project membership cannot be switched off."));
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
