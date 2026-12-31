package com.taskflow.support;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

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
 * Base for full-stack tests against real MySQL. All subclasses share one Spring context and one
 * container, so every test creates its own people instead of relying on clean tables. The auth service is
 * replaced by a {@link FakeUserDirectory}, the project service by a {@link FakeProjectDirectory} and the notification
 * service by a {@link RecordingEventDelivery}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({ TestcontainersConfiguration.class, RedisTestConfiguration.class, FakeAuthConfiguration.class,
		FakeProjectDirectory.class, RecordingEventDelivery.class, RecordingProjectEventReceiver.class })
public abstract class IntegrationTestSupport {

	@Autowired
	protected MockMvc mvc;

	@Autowired
	protected FakeUserDirectory directory;

	@Autowired
	protected FakeProjectDirectory projects;

	@Autowired
	protected RecordingEventDelivery notificationService;

	@Autowired
	protected RecordingProjectEventReceiver projectSignals;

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

	/** A live, active project owned by {@code owner}. */
	protected long createProject(TestUser owner, String name) {
		return projects.create(owner.getId(), name, "ACTIVE", null, null);
	}

	/** Makes {@code user} a member of the project, as {@code manager} would through the project service. */
	protected void addMember(TestUser manager, long projectId, TestUser user, String projectRole) {
		projects.setMember(projectId, user.getId(), projectRole);
	}

	protected static String json(MvcResult result, String path) throws Exception {
		return JsonPath.read(result.getResponse().getContentAsString(), path).toString();
	}
}
