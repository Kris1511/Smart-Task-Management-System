package com.taskflow.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;
import com.taskflow.common.security.Role;
import com.taskflow.common.security.SecurityProperties;
import com.taskflow.testsupport.FakeAuthConfiguration;
import com.taskflow.testsupport.FakeUserDirectory;
import com.taskflow.testsupport.RecordingEventDelivery;
import com.taskflow.testsupport.RecordingProjectEventReceiver;
import com.taskflow.testsupport.RedisTestConfiguration;
import com.taskflow.testsupport.TestAccessTokens;
import com.taskflow.testsupport.TestUser;
import com.taskflow.testsupport.TestcontainersConfiguration;

/**
 * Base for full-stack tests against real MySQL, with the auth and task services replaced by fakes. All tests share
 * one database, so every test creates its own people and projects.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({ TestcontainersConfiguration.class, RedisTestConfiguration.class, FakeAuthConfiguration.class,
		FakeTaskAssignments.class, RecordingEventDelivery.class, RecordingProjectEventReceiver.class })
public abstract class IntegrationTestSupport {

	@Autowired
	protected MockMvc mvc;

	@Autowired
	protected FakeUserDirectory directory;

	@Autowired
	protected FakeTaskAssignments taskService;

	@Autowired
	protected RecordingEventDelivery notificationService;

	@Autowired
	protected RecordingProjectEventReceiver projectSignals;

	@Autowired
	protected JdbcTemplate jdbc;

	@Autowired
	private SecurityProperties security;

	protected TestUser createUser(Role role) {
		return createUser(role, true);
	}

	protected TestUser createUser(Role role, boolean active) {
		return directory.add(role, active);
	}

	protected <B extends AbstractMockHttpServletRequestBuilder<B>> B as(TestUser user, B request) {
		return request.header(HttpHeaders.AUTHORIZATION, TestAccessTokens.bearer(security, user.getId(), user.getRole()));
	}

	protected MockHttpServletRequestBuilder as(TestUser user, MockHttpServletRequestBuilder request, String body) {
		return as(user, request).contentType(MediaType.APPLICATION_JSON).content(body);
	}

	/** Creates a project through the API as {@code owner} and returns its ID. */
	protected long createProject(TestUser owner, String name) throws Exception {
		return Long.parseLong(json(created(as(owner, post("/api/projects"), "{\"name\":\"" + name + "\"}")), "$.id"));
	}

	/** Adds {@code user} to the project as {@code manager}, with the given project role. */
	protected void addMember(TestUser manager, long projectId, TestUser user, String projectRole) throws Exception {
		created(as(manager, post("/api/projects/" + projectId + "/members"),
				"{\"userId\":" + user.getId() + ",\"projectRole\":\"" + projectRole + "\"}"));
	}

	private MvcResult created(MockHttpServletRequestBuilder request) throws Exception {
		MvcResult result = mvc.perform(request).andReturn();
		if (result.getResponse().getStatus() != 201) {
			throw new AssertionError("Test setup failed: " + result.getResponse().getContentAsString());
		}
		return result;
	}

	protected static String json(MvcResult result, String path) throws Exception {
		return JsonPath.read(result.getResponse().getContentAsString(), path).toString();
	}
}
