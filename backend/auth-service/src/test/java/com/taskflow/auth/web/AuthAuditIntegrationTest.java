package com.taskflow.auth.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.taskflow.auth.entity.User;
import com.taskflow.common.audit.AuditAction;
import com.taskflow.common.audit.AuditEvent;
import com.taskflow.common.audit.AuditSubject;
import com.taskflow.common.security.Role;
import com.taskflow.support.IntegrationTestSupport;

import jakarta.servlet.http.Cookie;

/** What the auth service reports to the audit log, and what it must never report. Also its limit per user. */
class AuthAuditIntegrationTest extends IntegrationTestSupport {

	private static final String NEW_PASSWORD = "Another-Horse-7";

	private ResultActions send(User user, MockHttpServletRequestBuilder request, String body) throws Exception {
		return mvc.perform(request.header(HttpHeaders.AUTHORIZATION, bearer(user)).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private List<AuditEvent> await(int count, long userId) {
		return notificationService.awaitAudit(count, e -> Long.valueOf(userId).equals(e.subjectId()));
	}

	private static String line(AuditEvent event) {
		return event.action() + " " + event.oldValue() + " -> " + event.newValue() + " by " + event.actorUserId();
	}

	@Test
	void signingInAndOutIsRecorded() throws Exception {
		User user = createUser(Role.EMPLOYEE);
		Cookie cookie = refreshCookie(login(user.getEmail(), PASSWORD));
		mvc.perform(post("/api/auth/refresh").cookie(cookie)).andExpect(status().isOk());
		mvc.perform(post("/api/auth/logout").cookie(cookie)).andExpect(status().isNoContent()); // with the cookie of another tab
		mvc.perform(post("/api/auth/logout").cookie(cookie)).andExpect(status().isNoContent());

		List<AuditEvent> events = await(2, user.getId());
		assertThat(events).extracting(AuditEvent::action).containsExactly(AuditAction.SIGNED_IN, AuditAction.SIGNED_OUT);
		assertThat(events).allSatisfy(event -> {
			assertThat(event.actorUserId()).isEqualTo(user.getId());
			assertThat(event.subjectType()).isEqualTo(AuditSubject.USER);
			assertThat(event.subjectName()).isEqualTo(user.getFullName());
		});
	}

	@Test
	void aFailedSignInIsRecordedWithoutWhatWasTyped() throws Exception {
		User user = createUser(Role.EMPLOYEE);
		User inactive = createUser(Role.EMPLOYEE, false);
		String unknown = "nobody-" + UUID.randomUUID() + "@test.local"; // people also type their password in here
		assertThat(login(user.getEmail(), "Not-My-Password-1").getResponse().getStatus()).isEqualTo(401);
		assertThat(login(inactive.getEmail(), PASSWORD).getResponse().getStatus()).isEqualTo(401);
		long unknownBefore = notificationService.auditOf(AuthAuditIntegrationTest::ofNobody).size();
		assertThat(login(unknown, "Not-My-Password-1").getResponse().getStatus()).isEqualTo(401);

		for (User somebody : List.of(user, inactive)) {
			AuditEvent failed = await(1, somebody.getId()).get(0);
			assertThat(failed.action()).isEqualTo(AuditAction.SIGN_IN_FAILED);
			assertThat(failed.actorUserId()).as("it may have been anybody").isNull();
		}
		notificationService.awaitAudit((int) unknownBefore + 1, AuthAuditIntegrationTest::ofNobody);
		assertThat(notificationService.arrived().toString()).doesNotContain(unknown, "Not-My-Password-1", user.getEmail());
	}

	private static boolean ofNobody(AuditEvent event) {
		return event.action() == AuditAction.SIGN_IN_FAILED && event.subjectId() == null && event.subjectName() == null;
	}

	@Test
	void aSessionThatWasUsedTwiceIsRecorded() throws Exception {
		User user = createUser(Role.EMPLOYEE);
		Cookie stolen = refreshCookie(login(user.getEmail(), PASSWORD));
		mvc.perform(post("/api/auth/refresh").cookie(stolen)).andExpect(status().isOk());
		jdbc.update("UPDATE refresh_tokens SET revoked_at = revoked_at - INTERVAL 5 MINUTE WHERE user_id = ? AND revoked_at IS NOT NULL",
				user.getId());
		mvc.perform(post("/api/auth/refresh").cookie(stolen)).andExpect(status().isUnauthorized());

		assertThat(await(2, user.getId()).get(1)).satisfies(event -> {
			assertThat(event.action()).isEqualTo(AuditAction.SESSION_REUSED);
			assertThat(event.actorUserId()).isNull();
		});
		assertThat(notificationService.arrived().toString()).doesNotContain(stolen.getValue());
	}

	@Test
	void whatAdministratorsDoWithAccountsIsRecorded() throws Exception {
		User admin = createUser(Role.ADMIN);
		String email = "u-" + UUID.randomUUID() + "@test.local";
		MvcResult created = send(admin, post("/api/users"), "{\"fullName\":\"Nina New\",\"email\":\"" + email + "\",\"password\":\""
				+ PASSWORD + "\",\"role\":\"EMPLOYEE\"}").andExpect(status().isCreated()).andReturn();
		long id = Long.parseLong(json(created, "$.id"));
		String path = "/api/users/" + id;
		send(admin, patch(path), "{\"role\":\"PROJECT_MANAGER\"}").andExpect(status().isOk());
		send(admin, patch(path), "{\"active\":false}").andExpect(status().isOk());
		send(admin, patch(path), "{\"active\":true,\"jobTitle\":\"Designer\"}").andExpect(status().isOk());
		send(admin, patch(path), "{\"active\":true,\"jobTitle\":\"Designer\"}").andExpect(status().isOk()); // changes nothing
		send(admin, post(path + "/password"), "{\"password\":\"" + NEW_PASSWORD + "\"}").andExpect(status().isNoContent());

		String by = " by " + admin.getId();
		assertThat(await(6, id)).extracting(AuthAuditIntegrationTest::line).containsExactly(
				"USER_CREATED null -> EMPLOYEE" + by,
				"USER_ROLE_CHANGED EMPLOYEE -> PROJECT_MANAGER" + by,
				"USER_DEACTIVATED null -> null" + by,
				"USER_ACTIVATED null -> null" + by,
				"USER_UPDATED Nina New -> Nina New, Designer" + by,
				"USER_PASSWORD_RESET null -> null" + by);
		assertThat(notificationService.arrived().toString()).doesNotContain(PASSWORD, NEW_PASSWORD, email, "$2a$", "{bcrypt}");
	}

	@Test
	void whatPeopleDoWithTheirOwnAccountIsRecorded() throws Exception {
		User user = createUser(Role.EMPLOYEE);
		send(user, patch("/api/auth/me"), "{\"fullName\":\"Olga Other\"}").andExpect(status().isOk());
		send(user, post("/api/auth/me/password"), "{\"currentPassword\":\"wrong\",\"newPassword\":\"" + NEW_PASSWORD + "\"}")
				.andExpect(status().isBadRequest());
		send(user, post("/api/auth/me/password"), "{\"currentPassword\":\"" + PASSWORD + "\",\"newPassword\":\"" + NEW_PASSWORD + "\"}")
				.andExpect(status().isOk());

		String by = " by " + user.getId();
		assertThat(await(2, user.getId())).extracting(AuthAuditIntegrationTest::line)
				.containsExactly("USER_UPDATED Test EMPLOYEE -> Olga Other" + by, "PASSWORD_CHANGED null -> null" + by);
	}

	@Test
	void theFirstAdministratorIsRecordedAsMadeByTheSystem() {
		assertThat(notificationService.awaitAudit(1, e -> e.action() == AuditAction.USER_CREATED && e.actorUserId() == null))
				.singleElement().satisfies(event -> assertThat(event.subjectName()).isEqualTo("Test Admin"));
	}

	// ---- Limits per user (taskflow-defaults.yml) ----

	@Test
	void changingPasswordsIsLimitedPerPerson() throws Exception {
		User admin = createUser(Role.ADMIN);
		long id = createUser(Role.EMPLOYEE).getId();
		String tooShort = "{\"password\":\"x\"}"; // counts as well, and costs no time
		for (int i = 0; i < 10; i++) {
			send(admin, post("/api/users/" + id + "/password"), tooShort).andExpect(status().isBadRequest());
		}
		send(admin, post("/api/users/" + id + "/password"), tooShort).andExpect(status().isTooManyRequests())
				.andExpect(header().exists(HttpHeaders.RETRY_AFTER))
				.andExpect(jsonPath("$.error").value("TOO_MANY_REQUESTS"));
		mvc.perform(get("/api/users").header(HttpHeaders.AUTHORIZATION, bearer(admin))).andExpect(status().isOk());
		send(createUser(Role.ADMIN), post("/api/users/" + id + "/password"), tooShort).andExpect(status().isBadRequest());
	}
}
