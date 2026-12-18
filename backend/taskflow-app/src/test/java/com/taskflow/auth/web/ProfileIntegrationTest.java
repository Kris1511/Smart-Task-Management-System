package com.taskflow.auth.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.taskflow.auth.entity.User;
import com.taskflow.common.security.Role;
import com.taskflow.support.IntegrationTestSupport;

import jakarta.servlet.http.Cookie;

/** The signed-in user's own profile and password (SRS: profile editing, password change). */
class ProfileIntegrationTest extends IntegrationTestSupport {

	private static final String NEW_PASSWORD = "Brand-New-Pass-7";

	private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, User user, String body) {
		return request.header(HttpHeaders.AUTHORIZATION, bearer(user)).contentType(MediaType.APPLICATION_JSON).content(body);
	}

	private String passwordBody(String current, String next) {
		return "{\"currentPassword\":\"" + current + "\",\"newPassword\":\"" + next + "\"}";
	}

	@Test
	void usersEditTheirOwnNameAndJobTitleButNotTheirRole() throws Exception {
		User user = createUser(Role.EMPLOYEE);

		mvc.perform(json(patch("/api/auth/me"), user,
				"{\"fullName\":\"  Asha Rao \",\"jobTitle\":\"QA Lead\",\"role\":\"ADMIN\",\"email\":\"x@evil.test\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.fullName").value("Asha Rao"))
				.andExpect(jsonPath("$.jobTitle").value("QA Lead"))
				.andExpect(jsonPath("$.role").value("EMPLOYEE"))
				.andExpect(jsonPath("$.email").value(user.getEmail()));

		mvc.perform(json(patch("/api/auth/me"), user, "{\"fullName\":\"Asha Rao\",\"jobTitle\":\"  \"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.jobTitle").doesNotExist());
		User stored = users.findById(user.getId()).orElseThrow();
		assertThat(stored.getRole()).isEqualTo(Role.EMPLOYEE);
		assertThat(stored.getJobTitle()).isNull();
	}

	@Test
	void profileValidation() throws Exception {
		User user = createUser(Role.EMPLOYEE);
		mvc.perform(json(patch("/api/auth/me"), user, "{\"fullName\":\"   \"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors[0].field").value("fullName"));
		mvc.perform(json(patch("/api/auth/me"), user, "{\"fullName\":\"" + "x".repeat(101) + "\"}"))
				.andExpect(status().isBadRequest());
	}

	@Test
	void changingThePasswordSignsOutOtherSessionsAndKeepsThisOne() throws Exception {
		User user = createUser(Role.EMPLOYEE);
		Cookie otherDevice = refreshCookie(login(user.getEmail(), PASSWORD));

		MvcResult changed = mvc.perform(json(post("/api/auth/me/password"), user, passwordBody(PASSWORD, NEW_PASSWORD)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.accessToken").isNotEmpty())
				.andExpect(jsonPath("$.user.id").value(user.getId()))
				.andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
				.andReturn();

		// The other device's session is gone; the new cookie from this response works.
		mvc.perform(post("/api/auth/refresh").cookie(otherDevice)).andExpect(status().isUnauthorized());
		mvc.perform(post("/api/auth/refresh").cookie(refreshCookie(changed))).andExpect(status().isOk());
		Integer revoked = jdbc.queryForObject("SELECT COUNT(*) FROM refresh_tokens WHERE user_id = ?"
				+ " AND revoked_reason = 'PASSWORD_CHANGED'", Integer.class, user.getId());
		assertThat(revoked).isPositive();

		assertThat(login(user.getEmail(), PASSWORD).getResponse().getStatus()).isEqualTo(401);
		assertThat(login(user.getEmail(), NEW_PASSWORD).getResponse().getStatus()).isEqualTo(200);
	}

	@Test
	void wrongCurrentPasswordIsRejectedAndRateLimited() throws Exception {
		User user = createUser(Role.EMPLOYEE);
		for (int i = 0; i < 5; i++) {
			mvc.perform(json(post("/api/auth/me/password"), user, passwordBody("Wrong-Pass-1", NEW_PASSWORD)))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.message").value("Current password is incorrect."))
					.andExpect(jsonPath("$.fieldErrors[0].field").value("currentPassword"));
		}
		// Too many wrong guesses: even the right password is refused for a while.
		mvc.perform(json(post("/api/auth/me/password"), user, passwordBody(PASSWORD, NEW_PASSWORD)))
				.andExpect(status().isTooManyRequests());
		assertThat(passwordEncoder.matches(PASSWORD, users.findById(user.getId()).orElseThrow().getPasswordHash())).isTrue();
	}

	@Test
	void newPasswordMustFollowThePolicyAndDiffer() throws Exception {
		User user = createUser(Role.EMPLOYEE);
		mvc.perform(json(post("/api/auth/me/password"), user, passwordBody(PASSWORD, "abcdefghij")))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("Password must mix letters with numbers or symbols."))
				.andExpect(jsonPath("$.fieldErrors[0].field").value("newPassword"));
		mvc.perform(json(post("/api/auth/me/password"), user, passwordBody(PASSWORD, "short1")))
				.andExpect(status().isBadRequest());
		mvc.perform(json(post("/api/auth/me/password"), user, passwordBody(PASSWORD, PASSWORD)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("New password must be different from the current one."));
	}

	@Test
	void requiresAuthentication() throws Exception {
		mvc.perform(patch("/api/auth/me").contentType(MediaType.APPLICATION_JSON).content("{\"fullName\":\"X\"}"))
				.andExpect(status().isUnauthorized());
		mvc.perform(post("/api/auth/me/password").contentType(MediaType.APPLICATION_JSON)
				.content(passwordBody(PASSWORD, NEW_PASSWORD))).andExpect(status().isUnauthorized());
		mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
	}
}
