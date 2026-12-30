package com.taskflow.notification.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

import com.taskflow.common.security.Role;
import com.taskflow.notification.api.HttpProjectEventReceiver;
import com.taskflow.notification.api.ProjectEventReceiver;
import com.taskflow.project.api.ProjectMembershipEvent;
import com.taskflow.project.api.ProjectMembershipEvent.Kind;
import com.taskflow.support.IntegrationTestSupport;
import com.taskflow.testsupport.LocalServiceClient;
import com.taskflow.testsupport.TestUser;

/** Contract test: the real {@link HttpProjectEventReceiver} of the other services against the real endpoints. */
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

	private ProjectEventReceiver client() {
		return new HttpProjectEventReceiver(LocalServiceClient.create("notification", port, restClient, serviceTokens, jsonMapper));
	}

	private List<Map<String, Object>> storedFor(TestUser user) {
		return jdbc.queryForList("SELECT type, message, reference_type, reference_id FROM notifications"
				+ " WHERE recipient_user_id = ? ORDER BY id", user.getId());
	}

	@Test
	void thePersonConcernedIsTold() {
		ProjectEventReceiver client = client();
		client.membershipChanged(event(Kind.ADDED, employee, "MANAGER"));
		client.membershipChanged(event(Kind.ROLE_CHANGED, employee, "MEMBER"));
		client.membershipChanged(event(Kind.REMOVED, employee, null));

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
		client().membershipChanged(event(Kind.ADDED, pm, "MEMBER"));
		employee.setActive(false);
		client().membershipChanged(event(Kind.ADDED, employee, "MEMBER"));
		assertThat(storedFor(pm)).isEmpty();
		assertThat(storedFor(employee)).isEmpty();
	}

	@Test
	void onlyServicesMaySendEvents() throws Exception {
		client().projectChanged(projectId); // allowed, and nobody is listening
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
