package com.taskflow.task.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.taskflow.support.IntegrationTestSupport;
import com.taskflow.testsupport.TestUser;

/** Helpers shared by the task tests. */
public abstract class TaskTestSupport extends IntegrationTestSupport {

	protected <B extends AbstractMockHttpServletRequestBuilder<B>> B as(TestUser user, B request) {
		return request.header(HttpHeaders.AUTHORIZATION, bearer(user));
	}

	protected MockHttpServletRequestBuilder as(TestUser user, MockHttpServletRequestBuilder request, String body) {
		return as(user, request).contentType(MediaType.APPLICATION_JSON).content(body);
	}

	/** Creates a task through the API; {@code extraJson} is appended inside the body, e.g. {@code ,"priority":"HIGH"}. */
	protected long createTask(TestUser manager, long projectId, String title, String extraJson) throws Exception {
		MvcResult result = mvc.perform(as(manager, post("/api/tasks"),
				"{\"projectId\":" + projectId + ",\"title\":\"" + title + "\"" + extraJson + "}")).andReturn();
		if (result.getResponse().getStatus() != 201) {
			throw new AssertionError("Task creation failed: " + result.getResponse().getContentAsString());
		}
		return Long.parseLong(json(result, "$.id"));
	}

	protected static String assignee(TestUser user) {
		return ",\"assigneeUserId\":" + user.getId();
	}
}
