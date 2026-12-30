package com.taskflow;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import com.taskflow.common.security.Role;
import com.taskflow.common.security.SecurityProperties;
import com.taskflow.support.FakeProjectDirectory;
import com.taskflow.support.RecordingTaskEventReceiver;
import com.taskflow.testsupport.FakeAuthConfiguration;
import com.taskflow.testsupport.FakeUserDirectory;
import com.taskflow.testsupport.TestAccessTokens;
import com.taskflow.testsupport.TestUser;
import com.taskflow.testsupport.TestcontainersConfiguration;

/** FR-10: without Redis (no RedisTestConfiguration here, so the port is closed) the service works from MySQL and is healthy. */
@SpringBootTest
@AutoConfigureMockMvc
@Import({ TestcontainersConfiguration.class, FakeAuthConfiguration.class, FakeProjectDirectory.class,
		RecordingTaskEventReceiver.class })
class RedisUnavailableTest {

	@Autowired
	private MockMvc mvc;

	@Autowired
	private FakeUserDirectory directory;

	@Autowired
	private FakeProjectDirectory projects;

	@Autowired
	private SecurityProperties security;

	@Test
	void changesAndFiguresWorkFromMySqlAlone() throws Exception {
		TestUser pm = directory.add(Role.PROJECT_MANAGER, true);
		String token = TestAccessTokens.bearer(security, pm.getId(), pm.getRole());
		long projectId = projects.create(pm.getId(), "No Redis", "ACTIVE", null, null);

		for (int tasks = 1; tasks <= 2; tasks++) {
			mvc.perform(post("/api/tasks").header(HttpHeaders.AUTHORIZATION, token).contentType(MediaType.APPLICATION_JSON)
					.content("{\"projectId\":" + projectId + ",\"title\":\"Task\"}")).andExpect(status().isCreated());
			mvc.perform(get("/api/dashboard/summary").header(HttpHeaders.AUTHORIZATION, token))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.statusDistribution[0].count").value(tasks));
			mvc.perform(get("/api/tasks/progress").param("projectIds", Long.toString(projectId)).header(HttpHeaders.AUTHORIZATION, token))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$[0].total").value(tasks));
		}
		mvc.perform(get("/actuator/health")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"));
		mvc.perform(get("/actuator/health/readiness")).andExpect(status().isOk());
	}
}
