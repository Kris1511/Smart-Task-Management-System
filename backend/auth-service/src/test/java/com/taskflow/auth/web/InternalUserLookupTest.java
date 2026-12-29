package com.taskflow.auth.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.LongStream;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

import com.taskflow.auth.api.HttpUserDirectory;
import com.taskflow.auth.api.UserLookupRequest;
import com.taskflow.auth.api.UserSummary;
import com.taskflow.auth.entity.User;
import com.taskflow.common.internal.InternalCallProperties;
import com.taskflow.common.internal.InternalTokenService;
import com.taskflow.common.internal.ServiceClients;
import com.taskflow.common.security.Role;
import com.taskflow.support.IntegrationTestSupport;

import tools.jackson.databind.json.JsonMapper;

/**
 * Contract test: the real {@link HttpUserDirectory} the other services use, over real HTTP, against the real
 * endpoint and database. A change that breaks either side fails here.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class InternalUserLookupTest extends IntegrationTestSupport {

	@LocalServerPort
	private int port;

	@Autowired
	private RestClient.Builder restClient;

	@Autowired
	private InternalTokenService tokens;

	@Autowired
	private JsonMapper jsonMapper;

	private HttpUserDirectory client() {
		InternalCallProperties properties = new InternalCallProperties("set", Duration.ofSeconds(60), Duration.ofSeconds(2),
				Duration.ofSeconds(10), 0, Duration.ZERO, Map.of("auth", URI.create("http://localhost:" + port)));
		return new HttpUserDirectory(new ServiceClients(restClient, properties, tokens, jsonMapper).forService("auth"));
	}

	@Test
	void otherServicesGetEveryFieldOfActiveAndInactiveUsers() {
		User manager = createUser(Role.PROJECT_MANAGER);
		manager.setJobTitle("Delivery lead");
		users.saveAndFlush(manager);
		User leaver = createUser(Role.EMPLOYEE, false);

		Map<Long, UserSummary> found = client().findByIds(List.of(manager.getId(), leaver.getId(), manager.getId(), 999_999_999L));

		assertThat(found).containsOnlyKeys(manager.getId(), leaver.getId());
		assertThat(found.get(manager.getId())).isEqualTo(new UserSummary(manager.getId(), manager.getFullName(),
				manager.getEmail(), "Delivery lead", Role.PROJECT_MANAGER, true));
		assertThat(found.get(leaver.getId()).active()).isFalse();
		assertThat(client().findById(leaver.getId())).isPresent();
		assertThat(client().findById(999_999_999L)).isEmpty();
		assertThat(client().findByIds(List.of())).isEmpty();
	}

	@Test
	void longIdListsAreSplitIntoBatches() {
		User user = createUser(Role.EMPLOYEE);
		List<Long> ids = new ArrayList<>(LongStream.rangeClosed(1, UserLookupRequest.MAX_IDS).map(i -> 900_000_000L + i)
				.boxed().toList());
		ids.add(user.getId());

		assertThat(client().findByIds(ids)).containsOnlyKeys(user.getId());
	}

	@Test
	void lookupNeedsAServiceTokenAndABoundedRequest() throws Exception {
		User admin = createUser(Role.ADMIN);
		String one = "{\"ids\":[" + admin.getId() + "]}";
		mvc.perform(post(HttpUserDirectory.LOOKUP_PATH).contentType(MediaType.APPLICATION_JSON).content(one))
				.andExpect(status().isUnauthorized());
		mvc.perform(post(HttpUserDirectory.LOOKUP_PATH).header(HttpHeaders.AUTHORIZATION, bearer(admin))
				.contentType(MediaType.APPLICATION_JSON).content(one))
				.andExpect(status().isUnauthorized());

		String service = "Bearer " + tokens.token();
		mvc.perform(post(HttpUserDirectory.LOOKUP_PATH).header(HttpHeaders.AUTHORIZATION, service)
				.contentType(MediaType.APPLICATION_JSON).content(one))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(1))
				.andExpect(jsonPath("$[0].email").value(admin.getEmail()))
				.andExpect(jsonPath("$[0].passwordHash").doesNotExist());
		String tooMany = LongStream.rangeClosed(1, UserLookupRequest.MAX_IDS + 1).mapToObj(Long::toString)
				.collect(Collectors.joining(",", "{\"ids\":[", "]}"));
		for (String bad : List.of(tooMany, "{}", "{\"ids\":[null]}")) {
			mvc.perform(post(HttpUserDirectory.LOOKUP_PATH).header(HttpHeaders.AUTHORIZATION, service)
					.contentType(MediaType.APPLICATION_JSON).content(bad))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.error").value("VALIDATION_FAILED"));
		}
	}
}
