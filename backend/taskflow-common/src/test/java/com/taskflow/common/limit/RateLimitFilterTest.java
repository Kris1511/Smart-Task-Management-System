package com.taskflow.common.limit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import com.jayway.jsonpath.JsonPath;
import com.taskflow.common.error.ErrorResponseWriter;
import com.taskflow.common.limit.RateLimitProperties.Rule;
import com.taskflow.common.redis.RedisAccess;

import tools.jackson.databind.json.JsonMapper;

/** Which requests count, for whom, and what somebody is told who sends too many. */
class RateLimitFilterTest {

	private static final Duration A_MINUTE = Duration.ofMinutes(1);
	private static final Rule WRITES = new Rule(List.of("POST", "DELETE"), List.of("/api/**"), 3, A_MINUTE);
	private static final Rule UPLOADS = new Rule(List.of("POST"), List.of("/api/tasks/{id}/attachments/**"), 1, A_MINUTE);

	private RateLimitFilter filter = filter(true, Map.of("writes", WRITES, "uploads", UPLOADS));

	private static RateLimitFilter filter(boolean enabled, Map<String, Rule> rules) {
		return new RateLimitFilter(new RateLimitProperties(enabled, rules), request -> request.getHeader("X-Caller"),
				new RateLimiter(new RedisAccess(null), Clock.systemUTC()),
				new ErrorResponseWriter(JsonMapper.builder().build(), Clock.systemUTC()));
	}

	private MockHttpServletResponse send(String caller, String method, String path) throws Exception {
		MockHttpServletRequest request = new MockHttpServletRequest(method, path);
		if (caller != null) {
			request.addHeader("X-Caller", caller);
		}
		MockHttpServletResponse response = new MockHttpServletResponse();
		MockFilterChain chain = new MockFilterChain();
		filter.doFilter(request, response, chain);
		assertThat(chain.getRequest() == null).as("refused before anything else happens").isEqualTo(response.getStatus() == 429);
		return response;
	}

	private int status(String caller, String method, String path) throws Exception {
		return send(caller, method, path).getStatus();
	}

	@Test
	void whoeverSendsTooManyIsToldWhenToTryAgain() throws Exception {
		for (int i = 0; i < 3; i++) {
			assertThat(status("anna", "POST", "/api/tasks")).isEqualTo(200);
		}
		MockHttpServletResponse refused = send("anna", "DELETE", "/api/projects/7");

		assertThat(refused.getStatus()).isEqualTo(429);
		assertThat(Long.parseLong(refused.getHeader("Retry-After"))).isBetween(1L, 60L);
		assertThat(refused.getContentType()).startsWith("application/json");
		assertThat((String) JsonPath.read(refused.getContentAsString(), "$.error")).isEqualTo("TOO_MANY_REQUESTS");
		assertThat((String) JsonPath.read(refused.getContentAsString(), "$.message")).matches("Too many requests\\. Please try again in \\d+ seconds\\.");
		assertThat((String) JsonPath.read(refused.getContentAsString(), "$.path")).isEqualTo("/api/projects/7");

		assertThat(status("ben", "POST", "/api/tasks")).as("everybody has a limit of their own").isEqualTo(200);
		assertThat(status("anna", "GET", "/api/tasks")).as("reading is not limited here").isEqualTo(200);
	}

	@Test
	void aRequestCountsForEveryRuleItMatches() throws Exception {
		assertThat(status("anna", "POST", "/api/tasks/5/attachments")).isEqualTo(200);
		assertThat(status("anna", "POST", "/api/tasks/6/attachments")).as("all tasks together").isEqualTo(429);
		assertThat(status("anna", "POST", "/api/tasks/5/comments")).isEqualTo(200);
	}

	@Test
	void requestsWithoutACallerAreNotLimited() throws Exception {
		for (int i = 0; i < 10; i++) {
			assertThat(status(null, "POST", "/api/tasks")).isEqualTo(200);
		}
	}

	@Test
	void limitsCanBeSwitchedOff() throws Exception {
		for (RateLimitFilter off : List.of(filter(false, Map.of("uploads", UPLOADS)),
				filter(true, Map.of("uploads", new Rule(UPLOADS.methods(), UPLOADS.paths(), 0, A_MINUTE))))) {
			filter = off;
			for (int i = 0; i < 5; i++) {
				assertThat(status("anna", "POST", "/api/tasks/5/attachments")).isEqualTo(200);
			}
		}
	}

	@Test
	void settingsThatMakeNoSenseStopTheStart() {
		assertThatIllegalArgumentException().isThrownBy(() -> new Rule(List.of(), List.of(), 1, A_MINUTE)).withMessageContaining("paths");
		assertThatIllegalArgumentException().isThrownBy(() -> new Rule(List.of(), List.of("/api/**"), -1, A_MINUTE)).withMessageContaining("limit");
		assertThatIllegalArgumentException().isThrownBy(() -> new Rule(List.of(), List.of("/api/**"), 1, Duration.ZERO)).withMessageContaining("period");
	}
}
