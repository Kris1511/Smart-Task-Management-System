package com.taskflow.auth.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.web.servlet.MvcResult;

import com.taskflow.auth.entity.User;
import com.taskflow.common.security.Role;
import com.taskflow.notification.api.AccountEmail.Kind;
import com.taskflow.support.AccountTestSupport;
import com.taskflow.testsupport.RedisTestConfiguration;

/** With Redis, the access tokens of an ended session stop working at once, not only when they expire. */
@Import(RedisTestConfiguration.class)
class EndedSessionsTest extends AccountTestSupport {

	@Autowired
	private StringRedisTemplate redis;

	private boolean works(SignedIn session) throws Exception {
		return as(session, get("/api/auth/me")).andReturn().getResponse().getStatus() == 200;
	}

	@Test
	void signingOutEndsTheAccessTokensToo() throws Exception {
		User user = createUser(Role.EMPLOYEE);
		SignedIn session = signIn(user, FIREFOX);
		SignedIn renewed = signedIn(user, mvc.perform(post("/api/auth/refresh").cookie(session.cookie())).andReturn());
		SignedIn other = signIn(user, IPHONE);
		assertThat(works(session)).isTrue();

		mvc.perform(post("/api/auth/logout").cookie(renewed.cookie())).andExpect(status().isNoContent());

		as(session, get("/api/auth/me")).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error").value("UNAUTHORIZED"));
		assertThat(works(renewed)).isFalse();
		assertThat(works(other)).isTrue();
	}

	@Test
	void anotherDeviceIsSignedOutAtOnce() throws Exception {
		User user = createUser(Role.EMPLOYEE);
		SignedIn here = signIn(user, FIREFOX);
		SignedIn phone = signIn(user, IPHONE);
		SignedIn tablet = signIn(user, IPHONE);
		String phoneId = json(as(phone, get("/api/auth/me/sessions")).andReturn(), "$[0].id");

		as(here, delete("/api/auth/me/sessions/" + phoneId)).andExpect(status().isNoContent());
		assertThat(works(phone)).isFalse();
		assertThat(works(tablet)).isTrue();
		as(here, delete("/api/auth/me/sessions")).andExpect(status().isNoContent());
		assertThat(works(tablet)).isFalse();
		assertThat(works(here)).isTrue();
	}

	@Test
	void aNewPasswordEndsAllButTheNewSession() throws Exception {
		User user = createUser(Role.EMPLOYEE);
		SignedIn here = signIn(user, FIREFOX);
		SignedIn phone = signIn(user, IPHONE);

		MvcResult changed = as(here, json(post("/api/auth/me/password"),
				"{\"currentPassword\":\"" + PASSWORD + "\",\"newPassword\":\"Brand-New-Pass-7\"}")).andExpect(status().isOk()).andReturn();

		assertThat(works(phone)).isFalse();
		assertThat(works(here)).as("the web app goes on with the new token").isFalse();
		assertThat(works(signedIn(user, changed))).isTrue();
	}

	@Test
	void aPasswordResetEndsAllSessions() throws Exception {
		User user = createUser(Role.EMPLOYEE);
		SignedIn session = signIn(user, FIREFOX);
		mvc.perform(json(post("/api/auth/password/forgot"), "{\"email\":\"" + user.getEmail() + "\"}")).andExpect(status().isAccepted());
		String token = emails.await(user, Kind.PASSWORD_RESET).secret();

		mvc.perform(json(post("/api/auth/password/reset"), "{\"token\":\"" + token + "\",\"password\":\"Brand-New-Pass-7\"}"))
				.andExpect(status().isNoContent());

		assertThat(works(session)).isFalse();
	}

	@Test
	void aDeactivatedPersonAndANewRoleAreSignedOutAtOnce() throws Exception {
		User admin = createUser(Role.ADMIN);
		for (String change : new String[] { "{\"active\":false}", "{\"role\":\"PROJECT_MANAGER\"}" }) {
			User user = createUser(Role.EMPLOYEE);
			SignedIn session = signIn(user, FIREFOX);
			as(admin, json(patch("/api/users/" + user.getId()), change)).andExpect(status().isOk());
			// An endpoint that does not look at the account itself.
			as(session, get("/api/auth/me/sign-ins")).andExpect(status().isUnauthorized());
		}
	}

	/** Longer is not needed: by then every token has expired. */
	@Test
	void redisForgetsWhenTheTokensHaveExpired() throws Exception {
		User user = createUser(Role.EMPLOYEE);
		SignedIn session = signIn(user, FIREFOX);
		String id = json(as(session, get("/api/auth/me/sessions")).andReturn(), "$[0].id");
		mvc.perform(post("/api/auth/logout").cookie(session.cookie())).andExpect(status().isNoContent());

		assertThat(redis.getExpire("ended-session:" + id)).isBetween(900L, 960L);
	}

	/** One limit for all instances, and no address in Redis. */
	@Test
	void requestsForLinksAreCountedWithoutTheAddress() throws Exception {
		User user = createUser(Role.EMPLOYEE);
		mvc.perform(json(post("/api/auth/password/forgot"), "{\"email\":\"" + user.getEmail() + "\"}")).andExpect(status().isAccepted());

		Map<Boolean, Long> keys = redis.keys("*").stream()
				.collect(Collectors.partitioningBy(key -> key.contains("password-reset"), Collectors.counting()));
		assertThat(keys.get(true)).isPositive();
		assertThat(redis.keys("*")).noneMatch(key -> key.contains("@"));
	}
}
