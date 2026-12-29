package com.taskflow.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.jayway.jsonpath.JsonPath;
import com.taskflow.common.security.Role;
import com.taskflow.common.security.SecurityProperties;
import com.taskflow.testsupport.FakeUserDirectory;
import com.taskflow.testsupport.TestAccessTokens;
import com.taskflow.testsupport.TestUser;
import com.taskflow.testsupport.TestcontainersConfiguration;

/**
 * Base for full-stack tests against real MySQL. All subclasses share one Spring context and one
 * container, so every test creates its own people instead of relying on clean tables. The auth service is
 * replaced by a {@link FakeUserDirectory}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({ TestcontainersConfiguration.class, IntegrationTestSupport.FakeAuth.class })
public abstract class IntegrationTestSupport {

	@Autowired
	protected MockMvc mvc;

	@Autowired
	protected FakeUserDirectory directory;

	@Autowired
	private SecurityProperties security;

	@Autowired
	protected JdbcTemplate jdbc;

	protected TestUser createUser(Role role) {
		return createUser(role, true);
	}

	protected TestUser createUser(Role role, boolean active) {
		return directory.add(role, active);
	}

	/** Authorization header value for a freshly signed access token. */
	protected String bearer(TestUser user) {
		return TestAccessTokens.bearer(security, user.getId(), user.getRole());
	}

	/** Creates a project through the API as {@code owner} and returns its ID. */
	protected long createProject(TestUser owner, String name) throws Exception {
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
	protected void addMember(TestUser manager, long projectId, TestUser user, String projectRole) throws Exception {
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

	@TestConfiguration(proxyBeanMethods = false)
	static class FakeAuth {

		/** Takes precedence over the HTTP client the application configures. */
		@Bean
		@Primary
		FakeUserDirectory fakeUserDirectory() {
			return new FakeUserDirectory();
		}
	}
}
