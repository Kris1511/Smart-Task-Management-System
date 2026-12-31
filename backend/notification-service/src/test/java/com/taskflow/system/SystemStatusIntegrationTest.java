package com.taskflow.system;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpServer;
import com.taskflow.common.security.Role;
import com.taskflow.support.IntegrationTestSupport;

/** The state of all services, with one that answers, one that fails and one that is away. */
class SystemStatusIntegrationTest extends IntegrationTestSupport {

	private static final List<Headers> ASKED = new CopyOnWriteArrayList<>();
	private static final HttpServer AUTH = service(200, """
			{"service":"auth-service","available":true,"startedAt":"2026-12-31T08:00:00Z","database":{"up":true,"millis":2},
			"redis":{"up":false,"millis":null},"memory":{"usedMb":80,"maxMb":192},
			"outgoingEvents":{"waiting":3,"oldestSince":"2026-12-31T09:00:00Z","failed":1},
			"jobs":[{"name":"outgoing-events","lastRunAt":"2026-12-31T09:01:00Z","lastMillis":12,"lastHandled":0,"failingSince":"2026-12-31T09:00:00Z"}],
			"addedLater":"a newer version may say more"}""");
	private static final HttpServer PROJECT = service(500, "{}");

	private static HttpServer service(int status, String answer) {
		try {
			HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
			server.createContext("/internal/status", exchange -> {
				ASKED.add(exchange.getRequestHeaders());
				byte[] body = answer.getBytes(StandardCharsets.UTF_8);
				exchange.getResponseHeaders().set("Content-Type", "application/json");
				exchange.sendResponseHeaders(status, body.length);
				exchange.getResponseBody().write(body);
				exchange.close();
			});
			server.start();
			return server;
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}

	@DynamicPropertySource
	static void services(DynamicPropertyRegistry registry) {
		registry.add("taskflow.internal.services.auth", () -> "http://127.0.0.1:" + AUTH.getAddress().getPort());
		registry.add("taskflow.internal.services.project", () -> "http://127.0.0.1:" + PROJECT.getAddress().getPort());
		registry.add("taskflow.internal.services.task", () -> "http://127.0.0.1:1");
	}

	@AfterAll
	static void stop() {
		AUTH.stop(0);
		PROJECT.stop(0);
	}

	@Test
	void administratorsSeeHowEachServiceIsDoing() throws Exception {
		ASKED.clear();
		mvc.perform(as(createUser(Role.ADMIN), get("/api/system/status")).header("X-Request-Id", "status-request-1"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.checkedAt").isNotEmpty())
				.andExpect(jsonPath("$.services.length()").value(4))
				.andExpect(jsonPath("$.services[0].service").value("auth-service"))
				.andExpect(jsonPath("$.services[0].available").value(true))
				.andExpect(jsonPath("$.services[0].outgoingEvents.waiting").value(3))
				.andExpect(jsonPath("$.services[0].jobs[0].failingSince").value("2026-12-31T09:00:00Z"))
				.andExpect(jsonPath("$.services[1].service").value("project-service"))
				.andExpect(jsonPath("$.services[1].available").value(false))
				.andExpect(jsonPath("$.services[2].service").value("task-service"))
				.andExpect(jsonPath("$.services[2].available").value(false))
				.andExpect(jsonPath("$.services[2].database").isEmpty())
				.andExpect(jsonPath("$.services[3].service").value("notification-service"))
				.andExpect(jsonPath("$.services[3].available").value(true))
				.andExpect(jsonPath("$.services[3].database.up").value(true))
				.andExpect(jsonPath("$.services[3].database.millis").isNumber())
				.andExpect(jsonPath("$.services[3].redis.up").value(false)) // there is none in this test
				.andExpect(jsonPath("$.services[3].memory.maxMb").isNumber())
				.andExpect(jsonPath("$.services[3].outgoingEvents").isEmpty())
				.andExpect(jsonPath("$.email.configured").value(false))
				.andExpect(jsonPath("$.liveConnections").value(0));
		assertThat(ASKED).isNotEmpty().allSatisfy(headers -> {
			assertThat(headers.getFirst("X-Request-Id")).isEqualTo("status-request-1");
			assertThat(headers.getFirst("Authorization")).startsWith("Bearer ");
		});
	}

	@Test
	void nobodyElseDoes() throws Exception {
		mvc.perform(as(createUser(Role.PROJECT_MANAGER), get("/api/system/status"))).andExpect(status().isForbidden());
		mvc.perform(as(createUser(Role.EMPLOYEE), get("/api/system/status"))).andExpect(status().isForbidden());
		mvc.perform(get("/api/system/status")).andExpect(status().isUnauthorized());
	}
}
