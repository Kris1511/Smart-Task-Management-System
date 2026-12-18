package com.taskflow.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.jayway.jsonpath.JsonPath;
import com.taskflow.TestcontainersConfiguration;
import com.taskflow.auth.entity.User;
import com.taskflow.auth.repository.UserRepository;
import com.taskflow.common.security.JwtTokenService;
import com.taskflow.common.security.Role;

import jakarta.servlet.http.Cookie;

/**
 * Base for full-stack tests against real MySQL. All subclasses share one Spring context and one
 * container, so every test creates its own users with unique emails instead of relying on a clean table.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
public abstract class IntegrationTestSupport {

	public static final String PASSWORD = "Correct-Horse-9";
	public static final String REFRESH_COOKIE = "taskflow_refresh";

	@Autowired
	protected MockMvc mvc;

	@Autowired
	protected UserRepository users;

	@Autowired
	protected PasswordEncoder passwordEncoder;

	@Autowired
	protected JwtTokenService jwt;

	@Autowired
	protected JdbcTemplate jdbc;

	protected User createUser(Role role) {
		return createUser(role, true);
	}

	protected User createUser(Role role, boolean active) {
		String email = "u-" + UUID.randomUUID().toString().substring(0, 12) + "@test.local";
		User user = new User("Test " + role, email, passwordEncoder.encode(PASSWORD), role);
		user.setActive(active);
		return users.saveAndFlush(user);
	}

	/** Authorization header value for a freshly signed access token. */
	protected String bearer(User user) {
		return "Bearer " + jwt.issue(user.getId(), user.getRole()).value();
	}

	protected MvcResult login(String email, String password) throws Exception {
		return mvc.perform(post("/api/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
				.andReturn();
	}

	/** Creates a project through the API as {@code owner} and returns its ID. */
	protected long createProject(User owner, String name) throws Exception {
		MvcResult result = mvc.perform(post("/api/projects")
				.header(HttpHeaders.AUTHORIZATION, bearer(owner))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"" + name + "\"}"))
				.andReturn();
		if (result.getResponse().getStatus() != 201) {
			throw new AssertionError("Project creation failed: " + result.getResponse().getContentAsString());
		}
		return Long.parseLong(json(result, "$.id"));
	}

	/** Adds {@code user} to the project as {@code manager}, with the given project role. */
	protected void addMember(User manager, long projectId, User user, String projectRole) throws Exception {
		MvcResult result = mvc.perform(post("/api/projects/" + projectId + "/members")
				.header(HttpHeaders.AUTHORIZATION, bearer(manager))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"userId\":" + user.getId() + ",\"projectRole\":\"" + projectRole + "\"}"))
				.andReturn();
		if (result.getResponse().getStatus() != 201) {
			throw new AssertionError("Adding member failed: " + result.getResponse().getContentAsString());
		}
	}

	protected static String json(MvcResult result, String path) throws Exception {
		return JsonPath.read(result.getResponse().getContentAsString(), path).toString();
	}

	/** Extracts the refresh cookie from the response's Set-Cookie header. */
	protected static Cookie refreshCookie(MvcResult result) {
		for (String header : result.getResponse().getHeaders(HttpHeaders.SET_COOKIE)) {
			if (header.startsWith(REFRESH_COOKIE + "=")) {
				String value = header.substring(REFRESH_COOKIE.length() + 1, header.indexOf(';'));
				return new Cookie(REFRESH_COOKIE, value);
			}
		}
		throw new AssertionError("No " + REFRESH_COOKIE + " cookie in response");
	}
}
