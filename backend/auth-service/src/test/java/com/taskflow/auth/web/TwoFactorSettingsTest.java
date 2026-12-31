package com.taskflow.auth.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import com.taskflow.auth.entity.User;
import com.taskflow.common.audit.AuditEvent;
import com.taskflow.common.security.Role;
import com.taskflow.notification.api.AccountEmail.Kind;
import com.taskflow.support.AccountTestSupport;

/** Turning two-factor sign-in on and off. */
class TwoFactorSettingsTest extends AccountTestSupport {

	private String startTurningOn(User user) throws Exception {
		return json(as(user, post("/api/auth/me/two-factor/code")).andExpect(status().isOk()).andReturn(), "$.challenge");
	}

	private ResultActions turnOn(User user, String challenge, String code) throws Exception {
		return as(user, json(put("/api/auth/me/two-factor"), codeBody(challenge, code)));
	}

	private ResultActions turnOff(User user, String password) throws Exception {
		return as(user, json(post("/api/auth/me/two-factor/disable"), "{\"password\":\"" + password + "\"}"));
	}

	private boolean isOn(User user) {
		return users.findById(user.getId()).orElseThrow().isTwoFactorEnabled();
	}

	private List<String> audited(User user, int count) {
		return notificationService.awaitAudit(count, e -> user.getId().equals(e.subjectId())).stream()
				.map((AuditEvent e) -> e.action() + " by " + e.actorUserId()).toList();
	}

	@Test
	void itIsTurnedOnWithACodeAndOffWithThePassword() throws Exception {
		User user = createUser(Role.EMPLOYEE);

		String challenge = startTurningOn(user);
		assertThat(emails.last(user).kind()).isEqualTo(Kind.TWO_FACTOR_CODE);
		assertThat(isOn(user)).as("not before the code was entered").isFalse();
		turnOn(user, challenge, emails.last(user).secret()).andExpect(status().isOk()).andExpect(jsonPath("$.twoFactorEnabled").value(true));
		assertThat(login(user.getEmail(), PASSWORD).getResponse().getStatus()).isEqualTo(202);

		turnOff(user, PASSWORD).andExpect(status().isOk()).andExpect(jsonPath("$.twoFactorEnabled").value(false));
		assertThat(login(user.getEmail(), PASSWORD).getResponse().getStatus()).isEqualTo(200);
		assertThat(emails.await(user, Kind.TWO_FACTOR_OFF).secret()).isNull();
		assertThat(audited(user, 3)).containsExactly("TWO_FACTOR_ENABLED by " + user.getId(), "TWO_FACTOR_DISABLED by " + user.getId(),
				"SIGNED_IN by " + user.getId());
	}

	@Test
	void aWrongCodeLeavesItOffAndIsCounted() throws Exception {
		User user = createUser(Role.EMPLOYEE);
		String challenge = startTurningOn(user);
		String code = emails.last(user).secret();

		for (int i = 0; i < 4; i++) {
			turnOn(user, challenge, another(code)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("WRONG_CODE"));
		}
		turnOn(user, challenge, another(code)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("CODE_EXPIRED"));
		turnOn(user, challenge, code).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("CODE_EXPIRED"));
		assertThat(isOn(user)).isFalse();
		assertThat(login(user.getEmail(), PASSWORD).getResponse().getStatus()).as("signing in is another matter").isEqualTo(200);
	}

	@Test
	void theCodeOfSomebodyElseIsWorthNothing() throws Exception {
		User user = createUser(Role.EMPLOYEE);
		User other = createUser(Role.EMPLOYEE);
		String challenge = startTurningOn(other);

		turnOn(user, challenge, emails.last(other).secret()).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error").value("CODE_EXPIRED"));
		assertThat(isOn(user)).isFalse();
		assertThat(isOn(other)).isFalse();
	}

	@Test
	void whatIsOnCannotBeTurnedOnAgain() throws Exception {
		as(createUserWithTwoFactor(), post("/api/auth/me/two-factor/code")).andExpect(status().isConflict());
	}

	@Test
	void withoutMailServerItCannotBeTurnedOnButOff() throws Exception {
		User user = createUser(Role.EMPLOYEE);
		User on = createUserWithTwoFactor();
		emails.setSetUp(false);
		try {
			as(user, post("/api/auth/me/two-factor/code")).andExpect(status().isConflict())
					.andExpect(jsonPath("$.error").value("EMAIL_NOT_SET_UP"));
			turnOff(on, PASSWORD).andExpect(status().isOk());
		} finally {
			emails.setSetUp(true);
		}
		assertThat(isOn(on)).isFalse();
	}

	@Test
	void theWrongPasswordDoesNotTurnItOff() throws Exception {
		User user = createUserWithTwoFactor();
		for (int i = 0; i < 5; i++) {
			turnOff(user, "Wrong-Pass-1").andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors[0].field").value("password"));
		}
		turnOff(user, PASSWORD).andExpect(status().isTooManyRequests());
		assertThat(isOn(user)).isTrue();
	}

	@Test
	void anAdministratorTurnsItOffForSomebodyElse() throws Exception {
		User user = createUserWithTwoFactor();
		User admin = createUser(Role.ADMIN);
		String challenge = startSignIn(user);

		as(admin, delete("/api/users/" + user.getId() + "/two-factor")).andExpect(status().isOk())
				.andExpect(jsonPath("$.twoFactorEnabled").value(false));
		as(admin, delete("/api/users/" + user.getId() + "/two-factor")).andExpect(status().isOk()); // changes nothing
		as(admin, delete("/api/users/999999999/two-factor")).andExpect(status().isNotFound());

		emails.await(user, Kind.TWO_FACTOR_OFF);
		enterCode(challenge, emails.to(user).get(0).secret()).andExpect(status().isBadRequest());
		assertThat(audited(user, 1)).containsExactly("TWO_FACTOR_DISABLED by " + admin.getId());
	}

	@Test
	void nobodyElseMay() throws Exception {
		User user = createUserWithTwoFactor();
		for (Role role : List.of(Role.EMPLOYEE, Role.PROJECT_MANAGER)) {
			as(createUser(role), delete("/api/users/" + user.getId() + "/two-factor")).andExpect(status().isForbidden());
		}
		mvc.perform(delete("/api/users/" + user.getId() + "/two-factor")).andExpect(status().isUnauthorized());
		mvc.perform(post("/api/auth/me/two-factor/code")).andExpect(status().isUnauthorized());
		mvc.perform(json(put("/api/auth/me/two-factor"), codeBody("x", "123456"))).andExpect(status().isUnauthorized());
		mvc.perform(json(post("/api/auth/me/two-factor/disable"), "{\"password\":\"x\"}")).andExpect(status().isUnauthorized());
		assertThat(isOn(user)).isTrue();
	}
}
