package com.taskflow.project.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.LongStream;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.client.RestClient;

import com.taskflow.common.internal.IdBatches;
import com.taskflow.common.internal.InternalTokenService;
import com.taskflow.common.security.CurrentUser;
import com.taskflow.common.security.Role;
import com.taskflow.project.api.HttpProjectDirectory;
import com.taskflow.project.api.ProjectDirectory;
import com.taskflow.project.entity.Project;
import com.taskflow.project.entity.ProjectMember;
import com.taskflow.project.entity.ProjectRole;
import com.taskflow.project.entity.ProjectStatus;
import com.taskflow.project.repository.ProjectMemberRepository;
import com.taskflow.project.repository.ProjectRepository;
import com.taskflow.support.IntegrationTestSupport;
import com.taskflow.testsupport.LocalServiceClient;
import com.taskflow.testsupport.ProjectDirectoryContract;
import com.taskflow.testsupport.TestUser;

import tools.jackson.databind.json.JsonMapper;

/**
 * Contract test: the real {@link HttpProjectDirectory} the other services use, over real HTTP, against the real
 * endpoints, access rules and database.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class InternalProjectLookupTest extends IntegrationTestSupport implements ProjectDirectoryContract {

	private static final String BASE = HttpProjectDirectory.BASE_PATH;

	@LocalServerPort
	private int port;

	@Autowired
	private RestClient.Builder restClient;

	@Autowired
	private InternalTokenService tokens;

	@Autowired
	private JsonMapper jsonMapper;

	@Autowired
	private ProjectRepository projects;

	@Autowired
	private ProjectMemberRepository members;

	@Override
	public ProjectDirectory directory() {
		return new HttpProjectDirectory(LocalServiceClient.create("project", port, restClient, tokens, jsonMapper));
	}

	@Override
	public CurrentUser person(Role role) {
		return new CurrentUser(createUser(role).getId(), role);
	}

	@Override
	public long project(CurrentUser owner, String name, String status, LocalDate start, LocalDate end) {
		Project project = new Project(name, owner.id(), ProjectStatus.valueOf(status));
		project.setDates(start, end);
		long id = projects.saveAndFlush(project).getId();
		member(id, owner, "OWNER");
		return id;
	}

	@Override
	public void member(long projectId, CurrentUser user, String projectRole) {
		members.saveAndFlush(new ProjectMember(projectId, user.id(), ProjectRole.valueOf(projectRole), now()));
	}

	@Override
	public void archive(long projectId) {
		Project project = projects.findById(projectId).orElseThrow();
		project.archive(now());
		projects.saveAndFlush(project);
	}

	private static Instant now() {
		return Instant.now().truncatedTo(ChronoUnit.MICROS);
	}

	private List<MockHttpServletRequestBuilder> everyEndpoint(long projectId) {
		String actor = "userId=1&role=ADMIN";
		return List.of(get(BASE + "/" + projectId + "/access?manage=false&" + actor), get(BASE + "/visible-ids?" + actor),
				get(BASE + "/visible?" + actor), get(BASE + "/" + projectId + "/members/1"),
				withIds(post(BASE + "/viewable?" + actor), List.of(projectId)),
				withIds(post(BASE + "/live-ids"), List.of(projectId)),
				withIds(post(BASE + "/memberships"), List.of(projectId)));
	}

	private static MockHttpServletRequestBuilder withIds(MockHttpServletRequestBuilder request, List<Long> ids) {
		return request.contentType(MediaType.APPLICATION_JSON)
				.content(ids.stream().map(String::valueOf).collect(Collectors.joining(",", "{\"projectIds\":[", "]}")));
	}

	private MockHttpServletRequestBuilder asService(MockHttpServletRequestBuilder request) {
		return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.token());
	}

	/** These endpoints take the caller's word for who the user is, so nobody but a service may get near them. */
	@Test
	void everyEndpointNeedsAServiceToken() throws Exception {
		TestUser admin = createUser(Role.ADMIN);
		long id = createProject(admin, "Guarded");
		for (MockHttpServletRequestBuilder anonymous : everyEndpoint(id)) {
			mvc.perform(anonymous).andExpect(status().isUnauthorized());
		}
		for (MockHttpServletRequestBuilder withUserToken : everyEndpoint(id)) {
			mvc.perform(as(admin, withUserToken)).andExpect(status().isUnauthorized());
		}
		for (MockHttpServletRequestBuilder withServiceToken : everyEndpoint(id)) {
			mvc.perform(asService(withServiceToken)).andExpect(status().isOk());
		}
	}

	@Test
	void incompleteOrOversizedRequestsAreRefused() throws Exception {
		for (String path : List.of("/visible", "/visible?userId=1", "/visible?role=ADMIN", "/visible?userId=1&role=BOSS",
				"/1/access?userId=1&role=ADMIN")) {
			mvc.perform(asService(get(BASE + path))).andExpect(status().isBadRequest());
		}
		List<Long> tooMany = LongStream.rangeClosed(1, IdBatches.MAX_IDS + 1).boxed().toList();
		for (String path : List.of("/live-ids", "/memberships", "/viewable?userId=1&role=ADMIN")) {
			mvc.perform(asService(withIds(post(BASE + path), tooMany))).andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.error").value("VALIDATION_FAILED"));
			mvc.perform(asService(post(BASE + path)).contentType(MediaType.APPLICATION_JSON).content("{}"))
					.andExpect(status().isBadRequest());
		}
	}
}
