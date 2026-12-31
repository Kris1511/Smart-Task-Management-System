package com.taskflow.auth.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.ResultActions;

import com.taskflow.auth.entity.User;
import com.taskflow.common.audit.AuditEvent;
import com.taskflow.common.security.Role;
import com.taskflow.notification.api.AccountEmail;
import com.taskflow.notification.api.AccountEmail.Kind;
import com.taskflow.support.AccountTestSupport;

/** Forgotten password: a link by email, and a new password with it. */
@ExtendWith(OutputCaptureExtension.class)
class PasswordResetTest extends AccountTestSupport {

	private static final String NEW_PASSWORD = "Brand-New-Pass-7";

	private ResultActions forgot(String email) throws Exception {
		return mvc.perform(json(post("/api/auth/password/forgot"), "{\"email\":\"" + email + "\"}"));
	}

	private ResultActions reset(String token, String password) throws Exception {
		return mvc.perform(json(post("/api/auth/password/reset"), "{\"token\":\"" + token + "\",\"password\":\"" + password + "\"}"));
	}

	private String linkFor(User user) throws Exception {
		forgot(user.getEmail()).andExpect(status().isAccepted());
		return emails.await(user, Kind.PASSWORD_RESET).secret();
	}

	private int signInStatus(User user, String password) throws Exception {
		return login(user.getEmail(), password).getResponse().getStatus();
	}

	@Test
	void aNewPasswordIsChosenWithTheLink() throws Exception {
		User user = createUser(Role.EMPLOYEE);
		SignedIn session = signIn(user, FIREFOX);

		forgot("  " + user.getEmail().toUpperCase() + " ").andExpect(status().isBadRequest()); // not an address
		forgot(user.getEmail().toUpperCase()).andExpect(status().isAccepted());
		AccountEmail email = emails.await(user, Kind.PASSWORD_RESET);
		assertThat(email.address()).isEqualTo(user.getEmail());
		assertThat(signInStatus(user, PASSWORD)).as("asking for a link changes nothing").isEqualTo(200);

		reset(email.secret(), NEW_PASSWORD).andExpect(status().isNoContent())
				.andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE)); // the person signs in as usual

		assertThat(signInStatus(user, PASSWORD)).isEqualTo(401);
		assertThat(signInStatus(user, NEW_PASSWORD)).isEqualTo(200);
		mvc.perform(post("/api/auth/refresh").cookie(session.cookie())).andExpect(status().isUnauthorized());
		emails.await(user, Kind.PASSWORD_CHANGED);
	}

	@Test
	void aLinkWorksOnceAndMakesTheOthersWorthless() throws Exception {
		User user = createUser(Role.EMPLOYEE);
		forgot(user.getEmail()).andExpect(status().isAccepted());
		forgot(user.getEmail()).andExpect(status().isAccepted());
		List<AccountEmail> links = emails.await(user, Kind.PASSWORD_RESET, 2);

		reset(links.get(1).secret(), NEW_PASSWORD).andExpect(status().isNoContent());

		for (AccountEmail link : links) {
			reset(link.secret(), "Yet-Another-Pass-8").andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.error").value("INVALID_RESET_LINK"));
		}
		assertThat(signInStatus(user, NEW_PASSWORD)).isEqualTo(200);
	}

	@Test
	void ofTwoRequestsWithTheSameLinkOneWorks() throws Exception {
		User user = createUser(Role.EMPLOYEE);
		String token = linkFor(user);

		List<Integer> results = together(List.of(() -> reset(token, NEW_PASSWORD).andReturn().getResponse().getStatus(),
				() -> reset(token, "Yet-Another-Pass-8").andReturn().getResponse().getStatus()));

		assertThat(results).containsExactlyInAnyOrder(204, 400);
	}

	@Test
	void anExpiredOrInventedLinkIsRefused() throws Exception {
		User user = createUser(Role.EMPLOYEE);
		String token = linkFor(user);
		jdbc.update("UPDATE password_reset_tokens SET expires_at = UTC_TIMESTAMP(6) WHERE user_id = ?", user.getId());

		reset(token, NEW_PASSWORD).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("INVALID_RESET_LINK"));
		reset("made-up", NEW_PASSWORD).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("INVALID_RESET_LINK"));
		assertThat(signInStatus(user, PASSWORD)).isEqualTo(200);
	}

	@Test
	void aLinkIsWorthlessOnceThePasswordWasChangedInAnotherWayOrTheAccountIsOff() throws Exception {
		User user = createUser(Role.EMPLOYEE);
		String token = linkFor(user);
		as(user, json(post("/api/auth/me/password"), "{\"currentPassword\":\"" + PASSWORD + "\",\"newPassword\":\"" + NEW_PASSWORD + "\"}"))
				.andExpect(status().isOk());
		reset(token, "Yet-Another-Pass-8").andExpect(jsonPath("$.error").value("INVALID_RESET_LINK"));

		User left = createUser(Role.EMPLOYEE);
		String second = linkFor(left);
		left.setActive(false);
		users.saveAndFlush(left);
		reset(second, NEW_PASSWORD).andExpect(jsonPath("$.error").value("INVALID_RESET_LINK"));
	}

	@Test
	void aRefusedPasswordDoesNotUseUpTheLink() throws Exception {
		User user = createUser(Role.EMPLOYEE);
		String token = linkFor(user);

		reset(token, "abcdefghij").andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors[0].field").value("password"));
		reset(token, "short1").andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("VALIDATION_FAILED"));
		reset(token, NEW_PASSWORD).andExpect(status().isNoContent());
	}

	@Test
	void theAnswerDoesNotTellWhetherThereIsAnAccount() throws Exception {
		User user = createUser(Role.EMPLOYEE);
		User inactive = createUser(Role.EMPLOYEE, false);
		String unknown = "nobody-" + UUID.randomUUID() + "@test.local";

		MockHttpServletResponse known = forgot(user.getEmail()).andReturn().getResponse();
		for (String address : List.of(inactive.getEmail(), unknown)) {
			MockHttpServletResponse other = forgot(address).andReturn().getResponse();
			assertThat(other.getStatus()).isEqualTo(known.getStatus()).isEqualTo(202);
			assertThat(other.getContentAsString()).isEqualTo(known.getContentAsString()).isEmpty();
			assertThat(other.getHeaderNames()).isEqualTo(known.getHeaderNames());
		}

		emails.await(user, Kind.PASSWORD_RESET);
		assertThat(emails.to(inactive)).isEmpty();
		// The limit is the same as well.
		for (String address : List.of(user.getEmail(), unknown)) {
			forgot(address).andExpect(status().isAccepted());
			forgot(address).andExpect(status().isAccepted());
			forgot(address).andExpect(status().isTooManyRequests()).andExpect(header().exists(HttpHeaders.RETRY_AFTER));
		}
		await().untilAsserted(() -> assertThat(emails.to(user)).hasSize(3));
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM password_reset_tokens WHERE user_id = ?", Integer.class, inactive.getId()))
				.isZero();
	}

	@Test
	void withoutMailServerEverybodyIsTold() throws Exception {
		User user = createUser(Role.EMPLOYEE);
		emails.setSetUp(false);
		try {
			for (String address : List.of(user.getEmail(), "nobody@test.local")) {
				forgot(address).andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("EMAIL_NOT_SET_UP"));
			}
		} finally {
			emails.setSetUp(true);
		}
	}

	/** Otherwise access to the mailbox alone would be enough to get in. */
	@Test
	void twoFactorSignInStaysOnAndWaitingCodesEnd() throws Exception {
		User user = createUserWithTwoFactor();
		String challenge = startSignIn(user);
		String code = emails.last(user).secret();
		String token = linkFor(user);

		reset(token, NEW_PASSWORD).andExpect(status().isNoContent());

		enterCode(challenge, code).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("CODE_EXPIRED"));
		assertThat(signInStatus(user, NEW_PASSWORD)).isEqualTo(202);
	}

	@Test
	void whoIsShutOutAfterWrongPasswordsGetsInWithANewOne() throws Exception {
		User user = createUser(Role.EMPLOYEE);
		for (int i = 0; i < 5; i++) {
			assertThat(signInStatus(user, "Wrong-Pass-1")).isEqualTo(401);
		}
		assertThat(signInStatus(user, PASSWORD)).isEqualTo(429);

		reset(linkFor(user), NEW_PASSWORD).andExpect(status().isNoContent());

		assertThat(signInStatus(user, NEW_PASSWORD)).isEqualTo(200);
	}

	@Test
	void bothStepsAreRecordedButNeverTheLinkOrTheAddress(CapturedOutput output) throws Exception {
		User user = createUser(Role.EMPLOYEE);
		String token = linkFor(user);
		String stored = jdbc.queryForMap("SELECT * FROM password_reset_tokens WHERE user_id = ?", user.getId()).values().stream()
				.map(String::valueOf).collect(Collectors.joining(" "));
		assertThat(stored).doesNotContain(token);
		reset(token, NEW_PASSWORD).andExpect(status().isNoContent());

		List<AuditEvent> events = notificationService.awaitAudit(2, e -> user.getId().equals(e.subjectId()));
		assertThat(events).extracting(e -> e.action() + " by " + e.actorUserId())
				.containsExactly("PASSWORD_RESET_REQUESTED by null", "PASSWORD_RESET_BY_EMAIL by " + user.getId());
		assertThat(events.toString() + output.getAll()).doesNotContain(token, user.getEmail(), NEW_PASSWORD);
	}
}
