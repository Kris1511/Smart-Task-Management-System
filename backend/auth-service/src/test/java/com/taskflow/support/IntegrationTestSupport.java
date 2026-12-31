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
import com.taskflow.auth.entity.User;
import com.taskflow.auth.repository.UserRepository;
import com.taskflow.common.security.Role;
import com.taskflow.common.security.SecurityProperties;
import com.taskflow.testsupport.RecordingEventDelivery;
import com.taskflow.testsupport.TestAccessTokens;
import com.taskflow.testsupport.TestcontainersConfiguration;

import jakarta.servlet.http.Cookie;

/**
 * Base for full-stack tests against real MySQL. All subclasses share one Spring context and one
 * container, so every test creates its own users with unique emails instead of relying on a clean table.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({ TestcontainersConfiguration.class, RecordingEventDelivery.class, RecordingAccountEmails.class })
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
	private SecurityProperties security;

	@Autowired
	protected JdbcTemplate jdbc;

	@Autowired
	protected RecordingEventDelivery notificationService;

	@Autowired
	protected RecordingAccountEmails emails;

	protected User createUser(Role role) {
		return createUser(role, true);
	}

	protected User createUser(Role role, boolean active) {
		String email = "u-" + UUID.randomUUID().toString().substring(0, 12) + "@test.local";
		User user = new User("Test " + role, email, passwordEncoder.encode(PASSWORD), role);
		user.setActive(active);
		return users.saveAndFlush(user);
	}

	/** Authorization header value for an access token that belongs to no session. For one that does, sign in. */
	protected String bearer(User user) {
		return TestAccessTokens.bearer(security, user.getId(), user.getRole());
	}

	protected MvcResult login(String email, String password) throws Exception {
		return mvc.perform(post("/api/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
				.andReturn();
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
