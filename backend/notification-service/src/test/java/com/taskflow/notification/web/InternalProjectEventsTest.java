package com.taskflow.notification.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

import com.taskflow.common.events.EventKind;
import com.taskflow.common.events.HttpEventDelivery;
import com.taskflow.common.internal.ServiceClient;
import com.taskflow.common.security.Role;
import com.taskflow.notification.api.HttpProjectEventReceiver;
import com.taskflow.project.api.ProjectMembershipEvent;
import com.taskflow.project.api.ProjectMembershipEvent.Kind;
import com.taskflow.support.IntegrationTestSupport;
import com.taskflow.testsupport.LocalServiceClient;
import com.taskflow.testsupport.TestUser;

/** Contract test: what the project service really sends ({@link HttpEventDelivery}, {@link HttpProjectEventReceiver}) against the real endpoints. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class InternalProjectEventsTest extends IntegrationTestSupport {

	private static final AtomicLong NEXT_PROJECT_ID = new AtomicLong(1);

	@LocalServerPort
	private int port;

	@Autowired
	private RestClient.Builder restClient;

	private TestUser pm;
	private TestUser employee;
	private long projectId;

	@BeforeEach
	void seed() {
		pm = createUser(Role.PROJECT_MANAGER);
		employee = createUser(Role.EMPLOYEE);
		projectId = NEXT_PROJECT_ID.getAndIncrement();
	}

	private ServiceClient notificationService() {
		return LocalServiceClient.create("notification", port, restClient, serviceTokens, jsonMapper);
	}

	private void deliver(ProjectMembershipEvent event) {
		new HttpEventDelivery(notificationService()).deliver(UUID.randomUUID().toString(), EventKind.MEMBERSHIP,
				jsonMapper.writeValueAsString(event));
	}

	private List<Map<String, Object>> storedFor(TestUser user) {
		return jdbc.queryForList("SELECT type, message, reference_type, reference_id FROM notifications"
				+ " WHERE recipient_user_id = ? ORDER BY id", user.getId());
	}

	@Test
	void thePersonConcernedIsTold() {
		deliver(event(Kind.ADDED, employee, "MANAGER"));
		deliver(event(Kind.ROLE_CHANGED, employee, "MEMBER"));
		deliver(event(Kind.REMOVED, employee, null));

		String actor = pm.getFullName();
		assertThat(storedFor(employee)).extracting(row -> row.get("type") + ": " + row.get("message")).containsExactly(
				"PROJECT_MEMBER_ADDED: " + actor + " added you to “Größe 😀” as a manager.",
				"PROJECT_ROLE_CHANGED: " + actor + " made you a member of “Größe 😀”.",
				"PROJECT_MEMBER_REMOVED: " + actor + " removed you from “Größe 😀”. Your unfinished tasks there are no longer"
						+ " assigned to you.");
		// Somebody who was removed cannot open the project, so there is no link.
		assertThat(storedFor(employee)).extracting(row -> row.get("reference_type") + " " + row.get("reference_id"))
				.containsExactly("PROJECT " + projectId, "PROJECT " + projectId, "null null");
		assertThat(storedFor(pm)).isEmpty();
	}

	@Test
	void ownActionsAndInactivePeopleAreSkipped() {
		deliver(event(Kind.ADDED, pm, "MEMBER"));
		employee.setActive(false);
		deliver(event(Kind.ADDED, employee, "MEMBER"));
		assertThat(storedFor(pm)).isEmpty();
		assertThat(storedFor(employee)).isEmpty();
	}

	@Test
	void onlyServicesMaySendEvents() throws Exception {
		new HttpProjectEventReceiver(notificationService()).projectChanged(projectId); // allowed, and nobody is listening
		String event = jsonMapper.writeValueAsString(event(Kind.ADDED, employee, "MEMBER"));
		TestUser admin = createUser(Role.ADMIN);
		for (String path : List.of("/internal/notifications/membership-events",
				"/internal/notifications/project-changes/" + projectId)) {
			mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(event)).andExpect(status().isUnauthorized());
			mvc.perform(as(admin, post(path), event)).andExpect(status().isUnauthorized());
		}
		assertThat(storedFor(employee)).isEmpty();
	}

	private ProjectMembershipEvent event(Kind kind, TestUser person, String role) {
		return new ProjectMembershipEvent(kind, projectId, "Größe 😀", person.getId(), pm.getId(), role);
	}
}
