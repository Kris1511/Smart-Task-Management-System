package com.taskflow.task.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import com.taskflow.common.security.Role;
import com.taskflow.task.api.TaskNotificationEvent;
import com.taskflow.task.api.TaskNotificationEvent.Kind;
import com.taskflow.testsupport.TestUser;

/** What the notification service is told about task changes, and that its absence never affects them. */
class TaskEventIntegrationTest extends TaskTestSupport {

	@Autowired
	private ApplicationEventPublisher publisher;

	@Autowired
	private PlatformTransactionManager transactionManager;

	private TestUser pm;
	private TestUser employee;
	private TestUser colleague;
	private long projectId;

	@BeforeEach
	void seed() throws Exception {
		pm = createUser(Role.PROJECT_MANAGER);
		employee = createUser(Role.EMPLOYEE);
		colleague = createUser(Role.EMPLOYEE);
		projectId = createProject(pm, "Events");
		addMember(pm, projectId, employee, "MEMBER");
		addMember(pm, projectId, colleague, "MEMBER");
	}

	private void update(long taskId, TestUser assignee, String priority) throws Exception {
		mvc.perform(as(pm, put("/api/tasks/" + taskId), "{\"title\":\"Move me\",\"assigneeUserId\":"
				+ (assignee == null ? null : assignee.getId()) + ",\"status\":\"TODO\",\"priority\":\"" + priority + "\"}"))
				.andExpect(status().isOk());
	}

	@Test
	void assignmentStatusAndCommentEventsCarryWhoAndWhat() throws Exception {
		long taskId = createTask(pm, projectId, "Write report", assignee(employee));
		mvc.perform(as(employee, patch("/api/tasks/" + taskId + "/status"), "{\"status\":\"IN_PROGRESS\"}"))
				.andExpect(status().isOk());
		mvc.perform(as(pm, post("/api/tasks/" + taskId + "/comments"), "{\"body\":\"Please add a test.\"}"))
				.andExpect(status().isCreated());

		assertThat(notificationService.awaitTaskEvents(taskId, 3)).containsExactly(
				new TaskNotificationEvent(Kind.ASSIGNED, taskId, "Write report", pm.getId(), employee.getId(), null,
						pm.getId(), null, null, List.of()),
				new TaskNotificationEvent(Kind.STATUS_CHANGED, taskId, "Write report", employee.getId(), employee.getId(),
						null, pm.getId(), "TODO", "IN_PROGRESS", List.of()),
				new TaskNotificationEvent(Kind.COMMENTED, taskId, "Write report", pm.getId(), employee.getId(), null,
						pm.getId(), null, "Please add a test.", List.of()));
	}

	@Test
	void reassigningNamesOldAndNewAssigneeAndEditsNameWhatChanged() throws Exception {
		long taskId = createTask(pm, projectId, "Move me", assignee(employee));
		update(taskId, colleague, "HIGH");
		update(taskId, colleague, "LOW");
		update(taskId, null, "LOW");

		List<TaskNotificationEvent> events = notificationService.awaitTaskEvents(taskId, 5);
		// A new assignee is told about the assignment only, not also about the other edits in the same save.
		assertThat(events).extracting(TaskNotificationEvent::kind)
				.startsWith(Kind.ASSIGNED).endsWith(Kind.PRIORITY_CHANGED, Kind.UNASSIGNED);
		assertThat(events.subList(1, 3)).extracting(TaskNotificationEvent::kind)
				.containsExactlyInAnyOrder(Kind.ASSIGNED, Kind.UNASSIGNED);
		assertThat(events.subList(1, 3)).allSatisfy(e -> {
			assertThat(e.assigneeUserId()).isEqualTo(colleague.getId());
			assertThat(e.previousAssigneeUserId()).isEqualTo(employee.getId());
		});
		assertThat(events.get(3).assigneeUserId()).isEqualTo(colleague.getId());
		assertThat(events.get(3)).extracting(TaskNotificationEvent::oldValue, TaskNotificationEvent::newValue)
				.containsExactly("HIGH", "LOW");
		assertThat(events.get(4).assigneeUserId()).isNull();
		assertThat(events.get(4).previousAssigneeUserId()).isEqualTo(colleague.getId());
	}

	@Test
	void eventsLeaveOnlyAfterCommitAndNeverAfterARollback() throws Exception {
		long taskId = createTask(pm, projectId, "Marker", "");
		TransactionTemplate outer = new TransactionTemplate(transactionManager);
		TransactionTemplate separate = new TransactionTemplate(transactionManager);
		separate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

		// One worker keeps the order, so once a later marker has arrived, an earlier event would have too.
		outer.executeWithoutResult(tx -> {
			publisher.publishEvent(event(taskId, "committed last"));
			separate.executeWithoutResult(inner -> publisher.publishEvent(event(taskId, "marker 1")));
			assertThat(notificationService.awaitTaskEvents(taskId, 1)).extracting(TaskNotificationEvent::newValue)
					.containsExactly("marker 1");
		});
		outer.executeWithoutResult(tx -> {
			publisher.publishEvent(event(taskId, "rolled back"));
			tx.setRollbackOnly();
		});
		outer.executeWithoutResult(tx -> publisher.publishEvent(event(taskId, "marker 2")));

		assertThat(notificationService.awaitTaskEvents(taskId, 3)).extracting(TaskNotificationEvent::newValue)
				.containsExactly("marker 1", "committed last", "marker 2");
	}

	@Test
	void taskChangesSucceedWhileTheNotificationServiceIsDown() throws Exception {
		long taskId = createTask(pm, projectId, "Keep going", assignee(employee));
		notificationService.awaitTaskEvents(taskId, 1);
		long other = createTask(pm, projectId, "Other", "");
		try {
			notificationService.setReachable(false);
			mvc.perform(as(employee, patch("/api/tasks/" + taskId + "/status"), "{\"status\":\"DONE\"}"))
					.andExpect(status().isOk());
			mvc.perform(as(pm, get("/api/tasks/" + taskId))).andExpect(jsonPath("$.status").value("DONE"));
			notificationService.awaitRefusals(1);
		}
		finally {
			notificationService.setReachable(true);
		}
		// What happened in the meantime arrives late, but it arrives, and once.
		assertThat(notificationService.awaitTaskEvents(taskId, 2)).extracting(TaskNotificationEvent::kind)
				.containsExactly(Kind.ASSIGNED, Kind.STATUS_CHANGED);
		mvc.perform(as(pm, post("/api/tasks/" + other + "/comments"), "{\"body\":\"Back\"}")).andExpect(status().isCreated());
		notificationService.awaitTaskEvents(other, 1);
		assertThat(notificationService.taskEventsOf(taskId)).hasSize(2);
	}

	private static TaskNotificationEvent event(long taskId, String text) {
		return new TaskNotificationEvent(Kind.COMMENTED, taskId, "Marker", 1, null, null, 2, null, text, List.of());
	}
}
