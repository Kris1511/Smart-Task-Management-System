package com.taskflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import com.taskflow.common.security.JwtTokenService;
import com.taskflow.common.security.Role;
import com.taskflow.common.web.CorrelationIdFilter;

/** Full application against real MySQL: startup, migrations, health and error handling end to end. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class TaskflowApplicationTests {

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private JwtTokenService tokens;

	private String adminBearer() {
		return "Bearer " + tokens.issue(1L, Role.ADMIN).value();
	}

	@Test
	void flywayMigrationsAreApplied() {
		Integer applied = jdbc.queryForObject(
				"SELECT COUNT(*) FROM flyway_schema_history WHERE success = TRUE AND version IN ('1', '2', '3', '4', '5', '6', '7')", Integer.class);
		assertThat(applied).isEqualTo(7);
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
}
