package com.taskflow.testsupport;

import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import com.taskflow.common.internal.InternalTokenService;
import com.taskflow.common.security.Role;
import com.taskflow.common.security.SecurityProperties;
import com.taskflow.common.web.CorrelationIdFilter;

/**
 * What every service must get right, against real MySQL: health, closed actuator, the standard error body and
 * the separation of user and service tokens. Each service extends this and adds its own migration check.
 */
@SpringBootTest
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
	void sensitiveActuatorEndpointsAreNotExposed() throws Exception {
		// Anonymous callers are stopped by the security filter before routing ...
		mvc.perform(get("/actuator/env")).andExpect(status().isUnauthorized());
		// ... and even an administrator finds nothing: the endpoints are not exposed at all.
		mvc.perform(get("/actuator/env").header("Authorization", adminBearer())).andExpect(status().isNotFound());
		mvc.perform(get("/actuator/beans").header("Authorization", adminBearer())).andExpect(status().isNotFound());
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
