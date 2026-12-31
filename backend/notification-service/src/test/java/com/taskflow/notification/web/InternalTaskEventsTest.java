package com.taskflow.notification.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

import com.taskflow.common.error.Exceptions.ServiceUnavailableException;
import com.taskflow.common.events.EventKind;
import com.taskflow.common.events.HttpEventDelivery;
import com.taskflow.common.security.Role;
import com.taskflow.support.IntegrationTestSupport;
import com.taskflow.task.api.TaskNotificationEvent;
import com.taskflow.task.api.TaskNotificationEvent.Kind;
import com.taskflow.testsupport.LocalServiceClient;
import com.taskflow.testsupport.TestUser;

/**
 * Contract test: the real {@link HttpEventDelivery} the task service uses, over real HTTP, against the real endpoint and
 * database.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class InternalTaskEventsTest extends IntegrationTestSupport {

	@LocalServerPort
	private int port;

	@Autowired
	private RestClient.Builder restClient;

	private TestUser pm;
	private TestUser employee;
	private long taskId;

	@BeforeEach
	void seed() {
		pm = createUser(Role.PROJECT_MANAGER);
		employee = createUser(Role.EMPLOYEE);
		taskId = newTaskId();
	}

	private void deliver(TaskNotificationEvent event) {
		deliver(UUID.randomUUID(), event);
	}

	private void deliver(UUID eventId, TaskNotificationEvent event) {
		new HttpEventDelivery(LocalServiceClient.create("notification", port, restClient, serviceTokens, jsonMapper))
				.deliver(eventId.toString(), EventKind.TASK, jsonMapper.writeValueAsString(event));
	}

	private List<Map<String, Object>> stored() {
		return jdbc.queryForList("SELECT recipient_user_id, type, message, reference_type FROM notifications"
				+ " WHERE reference_id = ? ORDER BY id", taskId);
	}

	@Test
	void everyKindOfEventArrivesWithAllItsFields() {
		String title = "Größe “prüfen” 😀";
		String actor = pm.getFullName();
		long pmId = pm.getId();
		long employeeId = employee.getId();
		deliver(new TaskNotificationEvent(Kind.ASSIGNED, taskId, title, pmId, employeeId, null, pmId, null, null, List.of()));
		deliver(new TaskNotificationEvent(Kind.UNASSIGNED, taskId, title, pmId, null, employeeId, pmId, null, null, List.of()));
		deliver(new TaskNotificationEvent(Kind.STATUS_CHANGED, taskId, title, pmId, employeeId, null, pmId, "TODO", "DONE", List.of()));
		deliver(new TaskNotificationEvent(Kind.UPDATED, taskId, title, pmId, employeeId, null, pmId, null, null, List.of("priority", "due date")));
		deliver(new TaskNotificationEvent(Kind.COMMENTED, taskId, title, pmId, employeeId, null, pmId, null, "x".repeat(5000), List.of()));

		assertThat(stored()).allSatisfy(row -> {
			assertThat(row.get("recipient_user_id")).isEqualTo(employeeId);
			assertThat(row.get("reference_type")).isEqualTo("TASK");
		}).extracting(row -> row.get("type") + ": " + row.get("message")).containsExactly(
				"TASK_ASSIGNED: " + actor + " assigned you “" + title + "”.",
				"TASK_UNASSIGNED: " + actor + " removed you from “" + title + "”.",
				"TASK_STATUS_CHANGED: " + actor + " moved “" + title + "” from To do to Done.",
				"TASK_UPDATED: " + actor + " changed the priority and due date of “" + title + "”.",
				"TASK_COMMENTED: " + actor + " commented on “" + title + "”: “" + "x".repeat(119) + "…”");
	}

	@Test
	void anEventThatArrivesAgainChangesNothing() {
		TestUser guest = createUser(Role.EMPLOYEE);
		UUID eventId = UUID.randomUUID();
		TaskNotificationEvent event = new TaskNotificationEvent(Kind.COMMENTED, taskId, "Task", pm.getId(), employee.getId(), null,
				pm.getId(), null, "Hello", List.of(), List.of(guest.getId()));
		deliver(eventId, event);
		deliver(eventId, event);
		assertThat(stored()).extracting(row -> row.get("recipient_user_id")).containsExactlyInAnyOrder(employee.getId(), guest.getId());

		deliver(event); // the same content as a new event is new
		assertThat(stored()).hasSize(4);
	}

	@Test
	void theSameEventTwiceAtTheSameTimeIsHandledOnce() throws Exception {
		UUID eventId = UUID.randomUUID();
		TaskNotificationEvent event = assigned(taskId, "Task", pm, employee);
		List<CompletableFuture<Void>> deliveries = Stream.generate(() -> CompletableFuture.runAsync(() -> deliver(eventId, event)))
				.limit(4).toList();
		for (CompletableFuture<Void> delivery : deliveries) {
			delivery.get(30, TimeUnit.SECONDS); // every sender is told that it arrived
		}
		assertThat(stored()).hasSize(1);
	}

	@Test
	void withoutTheAuthServiceNothingIsCreatedAndTheSenderIsTold() {
		try {
			directory.setReachable(false);
			assertThatThrownBy(() -> deliver(assigned(taskId, "Task", pm, employee)))
					.isInstanceOf(ServiceUnavailableException.class);
		}
		finally {
			directory.setReachable(true);
		}
		assertThat(stored()).isEmpty();
	}

	@Test
	void onlyServicesMaySendEventsAndIncompleteOnesAreRefused() throws Exception {
		String event = jsonMapper.writeValueAsString(assigned(taskId, "Task", pm, employee));
		mvc.perform(post(EventKind.Paths.TASK).contentType(MediaType.APPLICATION_JSON).content(event))
				.andExpect(status().isUnauthorized());
		mvc.perform(as(createUser(Role.ADMIN), post(EventKind.Paths.TASK), event))
				.andExpect(status().isUnauthorized());

		sendAsService(event.replace("\"ASSIGNED\"", "null")).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error").value("VALIDATION_FAILED"));
		sendAsService(event.replace("\"Task\"", "null")).andExpect(status().isBadRequest());
		sendAsService(event.replace("\"ASSIGNED\"", "\"EXPLODED\"")).andExpect(status().isBadRequest());
		sendAsService("{\"kind\":\"ASSIGNED\",\"taskTitle\":\"Task\",\"assigneeUserId\":" + employee.getId() + "}")
				.andExpect(status().isBadRequest());
		assertThat(stored()).isEmpty();
	}
}
