package com.taskflow.auth.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import com.taskflow.auth.entity.User;
import com.taskflow.common.security.Role;
import com.taskflow.support.IntegrationTestSupport;

import jakarta.servlet.http.Cookie;

/** Sign-in, session refresh/rotation, sign-out and rate limiting, end to end against MySQL. */
class AuthFlowIntegrationTest extends IntegrationTestSupport {

	@Test
	void loginReturnsAccessTokenAndHardenedRefreshCookie() throws Exception {
		User user = createUser(Role.EMPLOYEE);

		MvcResult result = login(user.getEmail(), PASSWORD);

		assertThat(result.getResponse().getStatus()).isEqualTo(200);
		assertThat(json(result, "$.tokenType")).isEqualTo("Bearer");
		assertThat(json(result, "$.expiresIn")).isEqualTo("900");
		assertThat(json(result, "$.accessToken")).isNotBlank();
		assertThat(json(result, "$.user.email")).isEqualTo(user.getEmail());
		assertThat(json(result, "$.user.role")).isEqualTo("EMPLOYEE");
		String body = result.getResponse().getContentAsString();
		assertThat(body).doesNotContain("password").doesNotContain(user.getPasswordHash());
		assertThat(result.getResponse().getHeader(HttpHeaders.CACHE_CONTROL)).isEqualTo("no-store");

		String cookie = result.getResponse().getHeader(HttpHeaders.SET_COOKIE);
		assertThat(cookie).startsWith(REFRESH_COOKIE + "=")
				.contains("HttpOnly", "Secure", "SameSite=Strict", "Path=/api/auth", "Max-Age=604800");
		// The raw refresh token is never stored; only its SHA-256 hash.
		String raw = refreshCookie(result).getValue();
		Integer stored = jdbc.queryForObject("SELECT COUNT(*) FROM refresh_tokens WHERE token_hash = ?", Integer.class, raw);
		assertThat(stored).isZero();
	}

	@Test
	void emailIsMatchedCaseInsensitively() throws Exception {
		User user = createUser(Role.EMPLOYEE);

		assertThat(login(user.getEmail().toUpperCase(), PASSWORD).getResponse().getStatus()).isEqualTo(200);
	}

	@Test
	void wrongPasswordUnknownEmailAndInactiveAccountAreIndistinguishable() throws Exception {
		User active = createUser(Role.EMPLOYEE);
		User inactive = createUser(Role.EMPLOYEE, false);

		List<MvcResult> results = List.of(
				login(active.getEmail(), "Wrong-Password-1"),
				login("nobody-" + active.getId() + "@test.local", PASSWORD),
				login(inactive.getEmail(), PASSWORD));

		for (MvcResult result : results) {
			assertThat(result.getResponse().getStatus()).isEqualTo(401);
			assertThat(json(result, "$.error")).isEqualTo("UNAUTHORIZED");
			assertThat(json(result, "$.message")).isEqualTo("Invalid email or password.");
			assertThat(result.getResponse().getHeader(HttpHeaders.SET_COOKIE)).isNull();
		}
	}

	@Test
	void invalidLoginRequestIsRejectedWithFieldErrors() throws Exception {
		mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"not-an-email\",\"password\":\"\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error").value("VALIDATION_FAILED"))
				.andExpect(jsonPath("$.fieldErrors[?(@.field == 'email')]").exists())
				.andExpect(jsonPath("$.fieldErrors[?(@.field == 'password')]").exists());
	}

	@Test
	void meRequiresValidToken() throws Exception {
		mvc.perform(get("/api/auth/me"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.error").value("UNAUTHORIZED"));
		mvc.perform(get("/api/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer not.a.jwt"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.error").value("UNAUTHORIZED"));
	}

	@Test
	void meReturnsTheTokenOwnerOnly() throws Exception {
		User user = createUser(Role.PROJECT_MANAGER);
		String token = json(login(user.getEmail(), PASSWORD), "$.accessToken");

		mvc.perform(get("/api/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(user.getId()))
				.andExpect(jsonPath("$.role").value("PROJECT_MANAGER"))
				.andExpect(jsonPath("$.passwordHash").doesNotExist());
	}

	@Test
	void refreshRotatesTheRefreshToken() throws Exception {
		User user = createUser(Role.EMPLOYEE);
		Cookie first = refreshCookie(login(user.getEmail(), PASSWORD));

		MvcResult refreshed = mvc.perform(post("/api/auth/refresh").cookie(first)).andReturn();

		assertThat(refreshed.getResponse().getStatus()).isEqualTo(200);
		assertThat(json(refreshed, "$.accessToken")).isNotBlank();
		assertThat(json(refreshed, "$.user.id")).isEqualTo(user.getId().toString());
		Cookie second = refreshCookie(refreshed);
		assertThat(second.getValue()).isNotEqualTo(first.getValue());
		assertThat(revokedReasons(user)).containsExactly("ROTATED");
	}

	@Test
	void parallelRefreshWithinGracePeriodIsAccepted() throws Exception {
		User user = createUser(Role.EMPLOYEE);
		Cookie cookie = refreshCookie(login(user.getEmail(), PASSWORD));

		mvc.perform(post("/api/auth/refresh").cookie(cookie)).andExpect(status().isOk());
		// A second tab presenting the same (just-rotated) token a moment later.
		mvc.perform(post("/api/auth/refresh").cookie(cookie)).andExpect(status().isOk());
	}

	@Test
	void reusingARotatedTokenAfterGraceRevokesTheWholeSession() throws Exception {
		User user = createUser(Role.EMPLOYEE);
		Cookie stolen = refreshCookie(login(user.getEmail(), PASSWORD));
		Cookie current = refreshCookie(mvc.perform(post("/api/auth/refresh").cookie(stolen)).andReturn());
		// Move the rotation outside the 30 s grace window.
		jdbc.update("UPDATE refresh_tokens SET revoked_at = revoked_at - INTERVAL 5 MINUTE WHERE user_id = ? AND revoked_at IS NOT NULL",
				user.getId());

		mvc.perform(post("/api/auth/refresh").cookie(stolen))
				.andExpect(status().isUnauthorized())
				.andExpect(header().string(HttpHeaders.SET_COOKIE, org.hamcrest.Matchers.containsString("Max-Age=0")));
		// The legitimate holder's newer token is revoked too.
		mvc.perform(post("/api/auth/refresh").cookie(current)).andExpect(status().isUnauthorized());
		assertThat(revokedReasons(user)).contains("REUSE_DETECTED");
	}

	@Test
	void expiredOrMissingRefreshTokenIsRejected() throws Exception {
		User user = createUser(Role.EMPLOYEE);
		Cookie cookie = refreshCookie(login(user.getEmail(), PASSWORD));
		jdbc.update("UPDATE refresh_tokens SET expires_at = UTC_TIMESTAMP(6) - INTERVAL 1 MINUTE WHERE user_id = ?", user.getId());

		mvc.perform(post("/api/auth/refresh").cookie(cookie)).andExpect(status().isUnauthorized());
		mvc.perform(post("/api/auth/refresh")).andExpect(status().isUnauthorized());
		mvc.perform(post("/api/auth/refresh").cookie(new Cookie(REFRESH_COOKIE, "made-up")))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void logoutRevokesTheSessionAndClearsTheCookie() throws Exception {
		User user = createUser(Role.EMPLOYEE);
		Cookie cookie = refreshCookie(login(user.getEmail(), PASSWORD));

		mvc.perform(post("/api/auth/logout").cookie(cookie))
				.andExpect(status().isNoContent())
				.andExpect(header().string(HttpHeaders.SET_COOKIE, org.hamcrest.Matchers.containsString("Max-Age=0")));

		mvc.perform(post("/api/auth/refresh").cookie(cookie)).andExpect(status().isUnauthorized());
		assertThat(revokedReasons(user)).containsExactly("LOGOUT");
		// Logging out without a session is harmless.
		mvc.perform(post("/api/auth/logout")).andExpect(status().isNoContent());
	}

	@Test
	void deactivatedUserCanNeitherRefreshNorUseMe() throws Exception {
		User user = createUser(Role.EMPLOYEE);
		MvcResult login = login(user.getEmail(), PASSWORD);
		String token = json(login, "$.accessToken");
		user.setActive(false);
		users.saveAndFlush(user);

		mvc.perform(post("/api/auth/refresh").cookie(refreshCookie(login))).andExpect(status().isUnauthorized());
		mvc.perform(get("/api/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void repeatedFailuresAreRateLimitedEvenForTheRightPassword() throws Exception {
		User user = createUser(Role.EMPLOYEE);
		for (int i = 0; i < 5; i++) {
			assertThat(login(user.getEmail(), "Wrong-Password-" + i).getResponse().getStatus()).isEqualTo(401);
		}

		MvcResult blocked = login(user.getEmail(), PASSWORD);

		assertThat(blocked.getResponse().getStatus()).isEqualTo(429);
		assertThat(json(blocked, "$.error")).isEqualTo("TOO_MANY_REQUESTS");
		assertThat(Long.parseLong(blocked.getResponse().getHeader(HttpHeaders.RETRY_AFTER))).isPositive();
	}

	/** The description of the API is off unless it is switched on (see ServiceBaselineTests). */
	@Test
	void theApiIsNotDescribedUnasked() throws Exception {
		mvc.perform(get("/v3/api-docs")).andExpect(status().isUnauthorized());
		mvc.perform(get("/v3/api-docs").header(HttpHeaders.AUTHORIZATION, bearer(createUser(Role.ADMIN)))).andExpect(status().isNotFound());
	}

	@Test
	void bootstrapAdministratorWasCreatedAndCanSignIn() throws Exception {
		MvcResult result = login("admin@test.local", "Admin-Test-Pass-1");

		assertThat(result.getResponse().getStatus()).isEqualTo(200);
		assertThat(json(result, "$.user.role")).isEqualTo("ADMIN");
		assertThat(json(result, "$.user.fullName")).isEqualTo("Test Admin");
	}

	private List<String> revokedReasons(User user) {
		return jdbc.queryForList("SELECT revoked_reason FROM refresh_tokens WHERE user_id = ? AND revoked_reason IS NOT NULL",
				String.class, user.getId());
	}
}
