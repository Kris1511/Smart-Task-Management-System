package com.taskflow.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.taskflow.common.events.EventKind;
import com.taskflow.common.events.HttpEventDelivery;
import com.taskflow.common.internal.InternalTokenService;
import com.taskflow.common.security.Role;
import com.taskflow.common.security.SecurityProperties;
import com.taskflow.project.api.ProjectDirectory;
import com.taskflow.task.api.TaskNotificationEvent;
import com.taskflow.task.api.TaskNotificationEvent.Kind;
import com.taskflow.testsupport.FakeAuthConfiguration;
import com.taskflow.testsupport.FakeUserDirectory;
import com.taskflow.testsupport.TestAccessTokens;
import com.taskflow.testsupport.TestUser;
import com.taskflow.testsupport.TestcontainersConfiguration;

import tools.jackson.databind.json.JsonMapper;

/**
 * Base for full-stack tests against real MySQL, with the auth and task services replaced by fakes. Task events
 * arrive the way the task service sends them: as JSON on the internal endpoint, with a service token.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({ TestcontainersConfiguration.class, FakeAuthConfiguration.class, FakeDueTaskQuery.class })
public abstract class IntegrationTestSupport {

	private static final AtomicLong NEXT_TASK_ID = new AtomicLong(1);

	@Autowired
	protected MockMvc mvc;

	@Autowired
	protected FakeUserDirectory directory;

	@Autowired
	protected FakeDueTaskQuery dueTasks;

	/** The project service; the only question it gets from here is who the members of a project are. */
	@MockitoBean
	protected ProjectDirectory projects;

	@Autowired
	protected JdbcTemplate jdbc;

	@Autowired
	protected InternalTokenService serviceTokens;

	@Autowired
	protected JsonMapper jsonMapper;

	@Autowired
	protected SecurityProperties security;

	protected TestUser createUser(Role role) {
		return directory.add(role, true);
	}

	protected static long newTaskId() {
		return NEXT_TASK_ID.getAndIncrement();
	}

	protected MockHttpServletRequestBuilder as(TestUser user, MockHttpServletRequestBuilder request) {
		return request.header(HttpHeaders.AUTHORIZATION, TestAccessTokens.bearer(security, user.getId(), user.getRole()));
	}

	protected MockHttpServletRequestBuilder as(TestUser user, MockHttpServletRequestBuilder request, String body) {
		return as(user, request).contentType(MediaType.APPLICATION_JSON).content(body);
	}

	/** Posts a body to the internal endpoint as the task service, with a new event ID. */
	protected ResultActions sendAsService(String body) throws Exception {
		return mvc.perform(post(EventKind.Paths.TASK)
				.header(HttpEventDelivery.EVENT_ID_HEADER, UUID.randomUUID())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + serviceTokens.token())
				.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	protected void send(TaskNotificationEvent event) throws Exception {
		sendAsService(jsonMapper.writeValueAsString(event)).andExpect(status().isNoContent());
	}

	protected static TaskNotificationEvent assigned(long taskId, String title, TestUser actor, TestUser assignee) {
		return new TaskNotificationEvent(Kind.ASSIGNED, taskId, title, actor.getId(), assignee.getId(), null, actor.getId(),
				null, null, List.of());
	}

	protected static TaskNotificationEvent commented(long taskId, String title, TestUser actor, TestUser assignee,
			TestUser reporter, String text) {
		return new TaskNotificationEvent(Kind.COMMENTED, taskId, title, actor.getId(), assignee.getId(), null,
				reporter.getId(), null, text, List.of());
	}
}
