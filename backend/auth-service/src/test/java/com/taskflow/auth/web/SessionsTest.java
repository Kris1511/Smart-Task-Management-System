package com.taskflow.auth.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MvcResult;

import com.jayway.jsonpath.JsonPath;
import com.taskflow.auth.entity.User;
import com.taskflow.common.audit.AuditAction;
import com.taskflow.common.security.Role;
import com.taskflow.support.AccountTestSupport;

/** Where somebody is signed in, and the history of sign-ins. That ended sessions end at once is in EndedSessionsTest. */
class SessionsTest extends AccountTestSupport {

	private static final String SESSIONS = "/api/auth/me/sessions";
	private static final String SIGN_INS = "/api/auth/me/sign-ins";

	private boolean goesOn(SignedIn session) throws Exception {
		return mvc.perform(post("/api/auth/refresh").cookie(session.cookie())).andReturn().getResponse().getStatus() == 200;
	}

	private String idOf(SignedIn session) throws Exception {
		return json(as(session, get(SESSIONS)).andReturn(), "$[0].id");
	}

	private List<String> history(User user) throws Exception {
		String body = as(user, get(SIGN_INS)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		List<String> results = JsonPath.read(body, "$.content[*].result");
		return results;
	}

	@Test
	void everybodySeesTheirOwnSessionsThePresentOneFirst() throws Exception {
		User user = createUser(Role.EMPLOYEE);
		SignedIn computer = signIn(user, FIREFOX);
		signIn(user, IPHONE);
		signIn(createUser(Role.EMPLOYEE), FIREFOX);

		as(computer, get(SESSIONS)).andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(2)))
				.andExpect(jsonPath("$[*].current", contains(true, false)))
				.andExpect(jsonPath("$[*].device", contains("Firefox on Windows", "Safari on iPhone")))
				.andExpect(jsonPath("$[0].ipAddress").value("127.0.0.1"))
				.andExpect(jsonPath("$[0].signedInAt").isNotEmpty())
				.andExpect(jsonPath("$[0].lastActiveAt").isNotEmpty())
				.andExpect(jsonPath("$[0].userId").doesNotExist());
	}

	@Test
	void aSessionStaysOneWhenItIsRenewed() throws Exception {
		User user = createUser(Role.EMPLOYEE);
		SignedIn session = signIn(user, FIREFOX);
		String id = idOf(session);

		MvcResult renewed = mvc.perform(post("/api/auth/refresh").cookie(session.cookie())).andExpect(status().isOk()).andReturn();

		as(signedIn(user, renewed), get(SESSIONS)).andExpect(jsonPath("$", hasSize(1)))
				.andExpect(jsonPath("$[0].id").value(id)).andExpect(jsonPath("$[0].current").value(true));
		assertThat(history(user)).containsExactly("SIGNED_IN");
	}

	@Test
	void sessionsFromBeforeTheHistoryAreListedToo() throws Exception {
		User user = createUser(Role.EMPLOYEE);
		SignedIn old = signIn(user, FIREFOX);
		jdbc.update("DELETE FROM login_activity WHERE user_id = ?", user.getId());

		as(old, get(SESSIONS)).andExpect(jsonPath("$", hasSize(1))).andExpect(jsonPath("$[0].device").isEmpty())
				.andExpect(jsonPath("$[0].signedInAt").isEmpty()).andExpect(jsonPath("$[0].lastActiveAt").isNotEmpty());
		as(old, delete(SESSIONS + "/" + idOf(old))).andExpect(status().isNoContent());
		assertThat(goesOn(old)).isFalse();
	}

	@Test
	void oneSessionIsEnded() throws Exception {
		User user = createUser(Role.EMPLOYEE);
		SignedIn computer = signIn(user, FIREFOX);
		SignedIn phone = signIn(user, IPHONE);
		String id = idOf(phone);

		as(computer, delete(SESSIONS + "/" + id)).andExpect(status().isNoContent());

		assertThat(goesOn(phone)).isFalse();
		assertThat(goesOn(computer)).isTrue();
		as(computer, get(SESSIONS)).andExpect(jsonPath("$[*].device", contains("Firefox on Windows")));
		as(computer, delete(SESSIONS + "/" + id)).andExpect(status().isNotFound());
		as(computer, get(SIGN_INS)).andExpect(jsonPath("$.content[0].endReason").value("ENDED_BY_USER"))
				.andExpect(jsonPath("$.content[0].endedAt").isNotEmpty());
		assertThat(notificationService.awaitAudit(3, e -> user.getId().equals(e.subjectId())).get(2)).satisfies(event -> {
			assertThat(event.action()).isEqualTo(AuditAction.SESSION_ENDED);
			assertThat(event.newValue()).isEqualTo("Safari on iPhone");
			assertThat(event.actorUserId()).isEqualTo(user.getId());
		});
	}

	@Test
	void theSessionOfSomebodyElseCannotBeEnded() throws Exception {
		SignedIn victim = signIn(createUser(Role.EMPLOYEE), FIREFOX);
		String id = idOf(victim);

		as(createUser(Role.EMPLOYEE), delete(SESSIONS + "/" + id)).andExpect(status().isNotFound());
		as(createUser(Role.ADMIN), delete(SESSIONS + "/" + id)).andExpect(status().isNotFound());
		as(createUser(Role.ADMIN), delete(SESSIONS)).andExpect(status().isNoContent());

		assertThat(goesOn(victim)).isTrue();
	}

	@Test
	void allOtherSessionsAreEnded() throws Exception {
		User user = createUser(Role.EMPLOYEE);
		SignedIn here = signIn(user, FIREFOX);
		SignedIn second = signIn(user, IPHONE);
		SignedIn third = signIn(user, IPHONE);

		as(here, delete(SESSIONS)).andExpect(status().isNoContent());

		assertThat(goesOn(here)).isTrue();
		assertThat(goesOn(second)).isFalse();
		assertThat(goesOn(third)).isFalse();
		as(here, delete(SESSIONS)).andExpect(status().isNoContent()); // none left, no matter
	}

	/** The key before the last one is good for another 30 seconds, for a second tab, but it must not bring a session back. */
	@Test
	void anEndedSessionDoesNotComeBackWithItsLastKeyButOne() throws Exception {
		User user = createUser(Role.EMPLOYEE);
		SignedIn here = signIn(user, FIREFOX);
		SignedIn phone = signIn(user, IPHONE);
		assertThat(goesOn(phone)).isTrue(); // its key is replaced
		assertThat(goesOn(phone)).isTrue(); // and is still good
		as(here, delete(SESSIONS + "/" + idOf(phone))).andExpect(status().isNoContent());

		assertThat(goesOn(phone)).isFalse();
		as(here, get(SESSIONS)).andExpect(jsonPath("$", hasSize(1)));

		SignedIn leaving = signIn(user, IPHONE);
		MvcResult renewed = mvc.perform(post("/api/auth/refresh").cookie(leaving.cookie())).andExpect(status().isOk()).andReturn();
		mvc.perform(post("/api/auth/logout").cookie(signedIn(user, renewed).cookie())).andExpect(status().isNoContent());
		assertThat(goesOn(leaving)).isFalse();
	}

	@Test
	void everyWayOutIsInTheHistory() throws Exception {
		User user = createUser(Role.EMPLOYEE);
		mvc.perform(post("/api/auth/logout").cookie(signIn(user, FIREFOX).cookie())).andExpect(status().isNoContent());
		SignedIn stolen = signIn(user, FIREFOX);
		assertThat(goesOn(stolen)).isTrue();
		jdbc.update("UPDATE refresh_tokens SET revoked_at = revoked_at - INTERVAL 5 MINUTE WHERE user_id = ? AND revoked_at IS NOT NULL",
				user.getId());
		assertThat(goesOn(stolen)).isFalse();
		signIn(user, FIREFOX);
		as(createUser(Role.ADMIN), json(patch("/api/users/" + user.getId()), "{\"role\":\"PROJECT_MANAGER\"}")).andExpect(status().isOk());

		as(user, get(SIGN_INS)).andExpect(jsonPath("$.content[*].endReason", contains("ADMIN", "REUSE_DETECTED", "LOGOUT")))
				.andExpect(jsonPath("$.content[*].endedAt", hasSize(3)));
	}

	/** The person did not sign in again, so there is no new line. */
	@Test
	void aNewPasswordIsNoNewSignIn() throws Exception {
		User user = createUser(Role.EMPLOYEE);
		SignedIn here = signIn(user, FIREFOX);
		signIn(user, IPHONE);
		MvcResult changed = as(here, json(post("/api/auth/me/password"),
				"{\"currentPassword\":\"" + PASSWORD + "\",\"newPassword\":\"Brand-New-Pass-7\"}")).andExpect(status().isOk()).andReturn();
		SignedIn now = signedIn(user, changed);

		as(now, get(SIGN_INS)).andExpect(jsonPath("$.content[*].device", contains("Safari on iPhone", "Firefox on Windows")))
				.andExpect(jsonPath("$.content[*].current", contains(false, true)))
				.andExpect(jsonPath("$.content[0].endReason").value("PASSWORD_CHANGED"))
				.andExpect(jsonPath("$.content[1].endReason").isEmpty());
		as(now, get(SESSIONS)).andExpect(jsonPath("$", hasSize(1))).andExpect(jsonPath("$[0].device").value("Firefox on Windows"));
	}

	@Test
	void failedAttemptsAreInTheHistory() throws Exception {
		User user = createUserWithTwoFactor();
		assertThat(login(user, "Wrong-Pass-1", IPHONE).getResponse().getStatus()).isEqualTo(401);
		startSignIn(user);
		enterCode(startSignIn(user), another(emails.last(user).secret())).andExpect(status().isBadRequest());
		enterCode(startSignIn(user), emails.last(user).secret()).andExpect(status().isOk());

		assertThat(history(user)).containsExactly("SIGNED_IN", "WRONG_CODE", "CODE_NOT_ENTERED", "WRONG_PASSWORD");
		as(user, get(SIGN_INS)).andExpect(jsonPath("$.content[3].device").value("Safari on iPhone"))
				.andExpect(jsonPath("$.content[3].ipAddress").value("127.0.0.1"))
				.andExpect(jsonPath("$.content[3].userId").doesNotExist());

		User inactive = createUser(Role.EMPLOYEE, false);
		login(inactive, PASSWORD, FIREFOX);
		as(createUser(Role.ADMIN), get("/api/users/" + inactive.getId() + "/sign-ins"))
				.andExpect(jsonPath("$.content[*].result", contains("ACCOUNT_INACTIVE")));
	}

	@Test
	void theHistoryComesInPages() throws Exception {
		User user = createUser(Role.EMPLOYEE);
		for (int i = 0; i < 3; i++) {
			signIn(user, FIREFOX);
		}
		as(user, get(SIGN_INS).param("size", "2").param("page", "1")).andExpect(jsonPath("$.totalElements").value(3))
				.andExpect(jsonPath("$.content", hasSize(1)));
		as(user, get(SIGN_INS).param("size", "500")).andExpect(status().isBadRequest());
	}

	@Test
	void onlyAdministratorsSeeTheHistoryOfOthers() throws Exception {
		User user = createUser(Role.EMPLOYEE);
		signIn(user, FIREFOX);
		String path = "/api/users/" + user.getId() + "/sign-ins";

		as(createUser(Role.ADMIN), get(path)).andExpect(status().isOk()).andExpect(jsonPath("$.content", hasSize(1)))
				.andExpect(jsonPath("$.content[*].current", everyItem(org.hamcrest.Matchers.is(false))));
		as(createUser(Role.ADMIN), get("/api/users/999999999/sign-ins")).andExpect(status().isNotFound());
		for (Role role : List.of(Role.EMPLOYEE, Role.PROJECT_MANAGER)) {
			as(createUser(role), get(path)).andExpect(status().isForbidden());
			as(createUser(role), get(SIGN_INS)).andExpect(jsonPath("$.content", hasSize(0)));
		}
		for (String mine : List.of(SESSIONS, SIGN_INS, path)) {
			mvc.perform(get(mine)).andExpect(status().isUnauthorized());
		}
		mvc.perform(delete(SESSIONS)).andExpect(status().isUnauthorized());
	}

	@Test
	void theBrowsersDescriptionOfItselfIsTakenWithCare() throws Exception {
		User user = createUser(Role.EMPLOYEE);
		login(user, PASSWORD, "Firefox/1 \t<script>alert(1)</script> " + "😀".repeat(400));
		mvc.perform(json(post("/api/auth/login"), "{\"email\":\"" + user.getEmail() + "\",\"password\":\"" + PASSWORD + "\"}"))
				.andExpect(status().isOk()); // none at all

		assertThat(jdbc.queryForObject("SELECT MAX(CHAR_LENGTH(user_agent)) FROM login_activity WHERE user_id = ?", Integer.class,
				user.getId())).isLessThanOrEqualTo(300);
		as(user, get(SIGN_INS)).andExpect(jsonPath("$.content[0].device").isEmpty()).andExpect(jsonPath("$.content[1].device").value("Firefox"));
	}

	/** The gateway passes the client's address on. */
	@Test
	void theAddressIsStoredAsTheServerSeesIt() throws Exception {
		User user = createUser(Role.EMPLOYEE);
		mvc.perform(json(post("/api/auth/login"), "{\"email\":\"" + user.getEmail() + "\",\"password\":\"" + PASSWORD + "\"}")
				.with(request -> {
					request.setRemoteAddr("2001:db8:85a3:8d3:1319:8a2e:370:7348");
					return request;
				}).header(HttpHeaders.USER_AGENT, FIREFOX)).andExpect(status().isOk());

		as(user, get(SIGN_INS)).andExpect(jsonPath("$.content[0].ipAddress").value("2001:db8:85a3:8d3:1319:8a2e:370:7348"));
	}
}
