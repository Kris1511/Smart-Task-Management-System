package com.taskflow.auth.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.taskflow.auth.entity.User;
import com.taskflow.common.security.Role;
import com.taskflow.notification.api.AccountEmail.Kind;
import com.taskflow.support.AccountTestSupport;

/** Signing in with a password and a code sent by email. */
@ExtendWith(OutputCaptureExtension.class)
class TwoFactorSignInTest extends AccountTestSupport {

	private String code(User user) {
		return emails.last(user).secret();
	}

	private ResultActions resend(String challenge) throws Exception {
		return mvc.perform(json(post("/api/auth/login/code/resend"), "{\"challenge\":\"" + challenge + "\"}"));
	}

	private void letAMinutePass(User user) {
		jdbc.update("UPDATE two_factor_codes SET sent_at = sent_at - INTERVAL 61 SECOND WHERE user_id = ?", user.getId());
	}

	@Test
	void thePasswordAloneIsNotEnough() throws Exception {
		User user = createUserWithTwoFactor();

		MvcResult first = login(user, PASSWORD, FIREFOX);

		assertThat(first.getResponse().getStatus()).isEqualTo(202);
		assertThat(json(first, "$.expiresIn")).isEqualTo("600");
		assertThat(json(first, "$.resendIn")).isEqualTo("60");
		assertThat(json(first, "$.resendsLeft")).isEqualTo("3");
		assertThat(first.getResponse().getHeader(HttpHeaders.CACHE_CONTROL)).isEqualTo("no-store");
		assertThat(first.getResponse().getHeader(HttpHeaders.SET_COOKIE)).isNull();
		assertThat(emails.to(user)).singleElement().satisfies(email -> {
			assertThat(email.kind()).isEqualTo(Kind.SIGN_IN_CODE);
			assertThat(email.address()).isEqualTo(user.getEmail());
			assertThat(email.secret()).matches("\\d{6}");
			assertThat(first.getResponse().getContentAsString()).doesNotContain("accessToken", email.secret(), user.getEmail());
		});
	}

	@Test
	void theCodeCompletesTheSignInOnce() throws Exception {
		User user = createUserWithTwoFactor();
		String challenge = startSignIn(user);

		MvcResult result = enterCode(challenge, code(user)).andExpect(status().isOk())
				.andExpect(jsonPath("$.user.id").value(user.getId()))
				.andExpect(jsonPath("$.user.twoFactorEnabled").value(true))
				.andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store")).andReturn();

		mvc.perform(post("/api/auth/refresh").cookie(refreshCookie(result))).andExpect(status().isOk());
		enterCode(challenge, code(user)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("CODE_EXPIRED"));
		assertThat(emails.to(user)).hasSize(1);
	}

	@Test
	void aCodeOnlyWorksForItsOwnAttempt() throws Exception {
		User user = createUserWithTwoFactor();
		User other = createUserWithTwoFactor();
		String challenge = startSignIn(user);
		startSignIn(other);

		// In one of a million runs both have the same code.
		if (!code(other).equals(code(user))) {
			enterCode(challenge, code(other)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("WRONG_CODE"));
		}
		enterCode("made-up", code(user)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("CODE_EXPIRED"));
		enterCode(challenge, code(user)).andExpect(status().isOk());
	}

	@Test
	void afterFiveWrongCodesTheAttemptIsOverAndThePasswordIsRefusedForAWhile() throws Exception {
		User user = createUserWithTwoFactor();
		String challenge = startSignIn(user);
		String wrong = another(code(user));

		for (int i = 0; i < 4; i++) {
			enterCode(challenge, wrong).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("WRONG_CODE"))
					.andExpect(jsonPath("$.fieldErrors[0].field").value("code"));
		}
		enterCode(challenge, wrong).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("CODE_EXPIRED"));
		enterCode(challenge, code(user)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("CODE_EXPIRED"));
		assertThat(login(user.getEmail(), PASSWORD).getResponse().getStatus()).as("no new codes to guess either").isEqualTo(429);
	}

	/** Otherwise somebody who knows the password could start again after every few codes, without end. */
	@Test
	void theRightPasswordDoesNotMakeWrongCodesForgotten() throws Exception {
		User user = createUserWithTwoFactor();
		for (int i = 0; i < 5; i++) {
			String challenge = startSignIn(user);
			enterCode(challenge, another(code(user))).andExpect(jsonPath("$.error").value("WRONG_CODE"));
		}

		assertThat(login(user.getEmail(), PASSWORD).getResponse().getStatus()).isEqualTo(429);
	}

	@Test
	void anExpiredCodeIsRefused() throws Exception {
		User user = createUserWithTwoFactor();
		String challenge = startSignIn(user);
		jdbc.update("UPDATE two_factor_codes SET expires_at = UTC_TIMESTAMP(6) WHERE user_id = ?", user.getId());

		enterCode(challenge, code(user)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("CODE_EXPIRED"));
		resend(challenge).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("CODE_EXPIRED"));
	}

	@Test
	void anotherCodeReplacesTheFirstAfterAMinute() throws Exception {
		User user = createUserWithTwoFactor();
		String challenge = startSignIn(user);
		String first = code(user);

		resend(challenge).andExpect(status().isTooManyRequests()).andExpect(header().exists(HttpHeaders.RETRY_AFTER));
		letAMinutePass(user);
		resend(challenge).andExpect(status().isOk()).andExpect(jsonPath("$.challenge").value(challenge))
				.andExpect(jsonPath("$.resendsLeft").value(2));

		assertThat(emails.to(user)).hasSize(2);
		if (!first.equals(code(user))) {
			enterCode(challenge, first).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("WRONG_CODE"));
		}
		enterCode(challenge, code(user)).andExpect(status().isOk());
	}

	@Test
	void onlyThreeMoreCodesAreSentForOneAttemptAndWrongOnesCountOn() throws Exception {
		User user = createUserWithTwoFactor();
		String challenge = startSignIn(user);
		enterCode(challenge, another(code(user))).andExpect(jsonPath("$.error").value("WRONG_CODE"));
		for (int left = 2; left >= 0; left--) {
			letAMinutePass(user);
			resend(challenge).andExpect(status().isOk()).andExpect(jsonPath("$.resendsLeft").value(left));
		}
		letAMinutePass(user);
		resend(challenge).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("CODE_EXPIRED"));

		assertThat(emails.to(user)).hasSize(4);
		assertThat(jdbc.queryForObject("SELECT wrong_attempts FROM two_factor_codes WHERE user_id = ?", Integer.class, user.getId()))
				.isEqualTo(1);
		enterCode(challenge, code(user)).andExpect(status().isOk()); // the last one still works
	}

	@Test
	void nobodyGetsMoreThanTenCodesPerHour() throws Exception {
		User user = createUserWithTwoFactor();
		String challenge = startSignIn(user);
		jdbc.update("UPDATE two_factor_codes SET times_sent = 10 WHERE user_id = ?", user.getId());

		MvcResult refused = login(user, PASSWORD, FIREFOX);

		assertThat(refused.getResponse().getStatus()).isEqualTo(429);
		assertThat(Long.parseLong(refused.getResponse().getHeader(HttpHeaders.RETRY_AFTER))).isBetween(3500L, 3601L);
		assertThat(emails.to(user)).hasSize(1);
		enterCode(challenge, code(user)).andExpect(status().isOk());

		User patient = createUserWithTwoFactor();
		startSignIn(patient);
		jdbc.update("UPDATE two_factor_codes SET times_sent = 10, created_at = created_at - INTERVAL 61 MINUTE WHERE user_id = ?",
				patient.getId());
		startSignIn(patient);
	}

	@Test
	void ofTwoRequestsWithTheSameCodeOneSignsIn() throws Exception {
		User user = createUserWithTwoFactor();
		String challenge = startSignIn(user);

		List<Integer> results = together(Collections.nCopies(4, () -> enterCode(challenge, code(user)).andReturn().getResponse().getStatus()));

		assertThat(results).containsOnlyOnce(200).containsOnly(200, 400);
	}

	@Test
	void wrongCodesAtTheSameTimeAreAllCounted() throws Exception {
		User user = createUserWithTwoFactor();
		String challenge = startSignIn(user);
		String wrong = another(code(user));

		together(Collections.nCopies(4, () -> enterCode(challenge, wrong).andReturn().getResponse().getStatus()));

		assertThat(jdbc.queryForObject("SELECT wrong_attempts FROM two_factor_codes WHERE user_id = ?", Integer.class, user.getId()))
				.isEqualTo(4);
	}

	@Test
	void whoWasDeactivatedInTheMeantimeStaysOutside() throws Exception {
		User user = createUserWithTwoFactor();
		String challenge = startSignIn(user);
		user.setActive(false);
		users.saveAndFlush(user);
		letAMinutePass(user);

		enterCode(challenge, code(user)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("CODE_EXPIRED"));
		resend(challenge).andExpect(status().isBadRequest());
		assertThat(emails.to(user)).hasSize(1);
	}

	@Test
	void aCodeForTheSettingsDoesNotSignAnybodyIn() throws Exception {
		User user = createUser(Role.EMPLOYEE);
		MvcResult started = as(user, post("/api/auth/me/two-factor/code")).andExpect(status().isOk()).andReturn();

		enterCode(json(started, "$.challenge"), code(user)).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error").value("CODE_EXPIRED"));
		as(user, json(put("/api/auth/me/two-factor"), codeBody(json(started, "$.challenge"), code(user)))).andExpect(status().isOk());
	}

	@Test
	void withoutMailServerTheReasonIsGiven() throws Exception {
		User user = createUserWithTwoFactor();
		emails.setSetUp(false);
		try {
			MvcResult result = login(user, PASSWORD, FIREFOX);
			assertThat(result.getResponse().getStatus()).isEqualTo(409);
			assertThat(json(result, "$.error")).isEqualTo("EMAIL_NOT_SET_UP");
		} finally {
			emails.setSetUp(true);
		}
	}

	@Test
	void invalidRequestsAreRefused() throws Exception {
		for (String body : List.of("{}", codeBody("", "123456"), codeBody("x", "12345"), codeBody("x", "12345a"), codeBody("x".repeat(101), "123456"))) {
			mvc.perform(json(post("/api/auth/login/code"), body)).andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.error").value("VALIDATION_FAILED"));
		}
		resend("").andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("VALIDATION_FAILED"));
	}

	@Test
	void theCodeIsNeitherStoredNorLoggedNorRecorded(CapturedOutput output) throws Exception {
		User user = createUserWithTwoFactor();
		String challenge = startSignIn(user);
		String code = code(user);

		Map<String, Object> row = jdbc.queryForMap("SELECT * FROM two_factor_codes WHERE user_id = ?", user.getId());
		String stored = row.values().stream().map(String::valueOf).collect(Collectors.joining(" "));
		assertThat(stored).doesNotContain(challenge).doesNotContainPattern("(?<!\\d)" + code + "(?!\\d)");
		assertThat((String) row.get("code_hash")).hasSize(64);

		enterCode(challenge, another(code)).andExpect(status().isBadRequest());
		enterCode(challenge, code).andExpect(status().isOk());
		notificationService.awaitAudit(2, e -> user.getId().equals(e.subjectId()));
		String everything = output.getAll() + notificationService.auditOf(e -> user.getId().equals(e.subjectId()));
		assertThat(everything).doesNotContain(challenge, user.getEmail()).doesNotContainPattern("(?<![\\da-f.])" + code + "(?![\\da-f])");
	}
}
