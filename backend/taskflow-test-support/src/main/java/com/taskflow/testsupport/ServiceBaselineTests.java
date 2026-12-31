package com.taskflow.testsupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import com.jayway.jsonpath.JsonPath;
import com.taskflow.common.docs.ApiDocsConfig;
import com.taskflow.common.internal.InternalTokenService;
import com.taskflow.common.security.Role;
import com.taskflow.common.security.SecurityProperties;
import com.taskflow.common.status.InternalStatusController;
import com.taskflow.common.web.CorrelationIdFilter;

/**
 * What every service must get right, against real MySQL: health, closed actuator, the standard error body and
 * the separation of user and service tokens. Each service extends this and adds its own migration check.
 */
@SpringBootTest(properties = "API_DOCS_ENABLED=true")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
public abstract class ServiceBaselineTests {

	@Autowired
	protected MockMvc mvc;

	@Autowired
	protected JdbcTemplate jdbc;

	@Autowired
	private SecurityProperties security;

	@Autowired
	private InternalTokenService serviceTokens;

	@Autowired
	@Qualifier("requestMappingHandlerMapping")
	private RequestMappingHandlerMapping endpoints;

	/** Successfully applied Flyway versions, in order. */
	protected List<String> appliedMigrations() {
		return jdbc.queryForList("SELECT version FROM flyway_schema_history WHERE success = TRUE ORDER BY installed_rank",
				String.class);
	}

	private String adminBearer() {
		return TestAccessTokens.bearer(security, 1L, Role.ADMIN);
	}

	@Test
	void healthIsUpWithoutDetails() throws Exception {
		mvc.perform(get("/actuator/health"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("UP"))
				.andExpect(jsonPath("$.components").doesNotExist());
	}

	@Test
	void livenessAndReadinessProbesAreAvailable() throws Exception {
		mvc.perform(get("/actuator/health/liveness")).andExpect(status().isOk());
		mvc.perform(get("/actuator/health/readiness")).andExpect(status().isOk());
	}

	@Test
	void noActuatorEndpointButHealthIsExposed() throws Exception {
		for (String path : List.of("/actuator", "/actuator/info", "/actuator/env", "/actuator/beans")) {
			// Anonymous callers are stopped by the security filter before routing ...
			mvc.perform(get(path)).andExpect(status().isUnauthorized());
			// ... and even an administrator finds nothing: the endpoints are not exposed at all.
			mvc.perform(get(path).header("Authorization", adminBearer())).andExpect(status().isNotFound());
		}
	}

	@Test
	void anonymousRequestToAnyApiPathIsUnauthorizedWithStandardBody() throws Exception {
		mvc.perform(get("/api/does-not-exist"))
				.andExpect(status().isUnauthorized())
				.andExpect(header().exists(CorrelationIdFilter.HEADER))
				.andExpect(jsonPath("$.status").value(401))
				.andExpect(jsonPath("$.error").value("UNAUTHORIZED"))
				.andExpect(jsonPath("$.path").value("/api/does-not-exist"))
				.andExpect(jsonPath("$.requestId").isNotEmpty());
	}

	@Test
	void unknownApiPathReturnsStandardErrorBody() throws Exception {
		mvc.perform(get("/api/does-not-exist").header("Authorization", adminBearer()))
				.andExpect(status().isNotFound())
				.andExpect(header().exists(CorrelationIdFilter.HEADER))
				.andExpect(jsonPath("$.status").value(404))
				.andExpect(jsonPath("$.error").value("NOT_FOUND"))
				.andExpect(jsonPath("$.path").value("/api/does-not-exist"))
				.andExpect(jsonPath("$.requestId").isNotEmpty())
				.andExpect(jsonPath("$.timestamp").isNotEmpty());
	}

	/** Adding an endpoint without a description fails here. */
	@Test
	void everyPublicEndpointIsDescribed() throws Exception {
		String description = mvc.perform(get(ApiDocsConfig.PATH)).andExpect(status().isOk()).andReturn().getResponse()
				.getContentAsString(StandardCharsets.UTF_8);
		Map<String, Map<String, Map<String, Object>>> paths = JsonPath.read(description, "$.paths");
		List<String> described = new ArrayList<>();
		paths.forEach((path, operations) -> operations.forEach((method, operation) -> {
			String name = method.toUpperCase(Locale.ROOT) + " " + path;
			described.add(name);
			assertThat(operation.get("summary")).as("@Operation(summary) of " + name).asString().isNotBlank();
			assertThat(operation.get("tags")).as("@Tag of " + name).asInstanceOf(InstanceOfAssertFactories.LIST).hasSize(1);
			Map<String, Object> answers = JsonPath.read(operation, "$.responses");
			assertThat(answers.keySet()).as("answers of " + name).contains("401", "429").anyMatch(code -> code.startsWith("2"));
			assertThat(operation.toString()).as("who asks is known from the token: " + name).doesNotContainPattern("\\bactor|CurrentUser");
		}));
		List<String> existing = new ArrayList<>();
		endpoints.getHandlerMethods().keySet().forEach(mapping -> mapping.getPatternValues().stream()
				.filter(path -> path.startsWith("/api/")).forEach(path -> mapping.getMethodsCondition().getMethods()
						.forEach(method -> existing.add(method + " " + path))));
		assertThat(existing).isNotEmpty();
		assertThat(described).containsExactlyInAnyOrderElementsOf(existing);
		assertThat(description).doesNotContain("/internal/", "/actuator");
	}

	@Test
	void theStateOfTheServiceIsForOtherServicesOnly() throws Exception {
		mvc.perform(get(InternalStatusController.PATH).header(HttpHeaders.AUTHORIZATION, "Bearer " + serviceTokens.token()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.service").value(endsWith("-service")))
				.andExpect(jsonPath("$.available").value(true))
				.andExpect(jsonPath("$.database.up").value(true))
				.andExpect(jsonPath("$.jobs").isArray());
		mvc.perform(get(InternalStatusController.PATH).header(HttpHeaders.AUTHORIZATION, adminBearer())).andExpect(status().isUnauthorized());
		mvc.perform(get(InternalStatusController.PATH)).andExpect(status().isUnauthorized());
	}

	@Test
	void userAndServiceTokensEachOpenOnlyTheirOwnPaths() throws Exception {
		mvc.perform(post("/internal/does-not-exist")).andExpect(status().isUnauthorized());
		mvc.perform(post("/internal/does-not-exist").header(HttpHeaders.AUTHORIZATION, adminBearer()))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.message").value(startsWith("A valid service token")));
		String service = "Bearer " + serviceTokens.token();
		mvc.perform(post("/internal/does-not-exist").header(HttpHeaders.AUTHORIZATION, service))
				.andExpect(status().isNotFound());
		mvc.perform(get("/api/does-not-exist").header(HttpHeaders.AUTHORIZATION, service))
				.andExpect(status().isUnauthorized());
	}
}
