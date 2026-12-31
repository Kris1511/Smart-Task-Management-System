package com.taskflow.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.util.List;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.jayway.jsonpath.JsonPath;
import com.taskflow.common.limit.RateLimitProperties;

/** The limits per client address, and the log line of each request. There is no Redis, so the gateway counts by itself. */
@ExtendWith(OutputCaptureExtension.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
		"taskflow.gateway.cors-allowed-origins=" + ApiGatewayTest.WEB, "RATE_LIMIT_SIGN_IN=3" })
class AddressLimitsTest {

	private static final StubService SERVICE = new StubService("stub");

	@LocalServerPort
	private int port;

	@Autowired
	private RateLimitProperties limits;

	private final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

	@DynamicPropertySource
	static void serviceUrls(DynamicPropertyRegistry registry) {
		for (String name : List.of("auth", "project", "task", "notification")) {
			registry.add("taskflow.gateway.services." + name, SERVICE::url);
		}
	}

	@AfterAll
	static void closeStub() {
		SERVICE.close();
	}

	private HttpResponse<String> send(String method, String path, String... headers) throws Exception {
		HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path));
		if (headers.length > 0) {
			request.headers(headers);
		}
		return http.send(request.method(method, BodyPublishers.ofString("{}")).build(), BodyHandlers.ofString());
	}

	@Test
	void whoeverTriesTooManySignInsIsStoppedBeforeTheServiceIsAsked() throws Exception {
		SERVICE.reset("stub");
		for (String path : List.of("/api/auth/login", "/api/auth/login/code", "/api/auth/login/code/resend")) {
			// An address the client makes up does not help it.
			assertThat(send("POST", path, "X-Forwarded-For", "203.0.113." + path.length()).statusCode()).isEqualTo(200);
		}
		HttpResponse<String> refused = send("POST", "/api/auth/login", "X-Forwarded-For", "203.0.113.9", "Origin", ApiGatewayTest.WEB);

		assertThat(refused.statusCode()).isEqualTo(429);
		assertThat(Long.parseLong(refused.headers().firstValue("Retry-After").orElseThrow())).isBetween(1L, 60L);
		assertThat((String) JsonPath.read(refused.body(), "$.error")).isEqualTo("TOO_MANY_REQUESTS");
		assertThat((String) JsonPath.read(refused.body(), "$.requestId")).isNotBlank();
		assertThat(refused.headers().allValues("Access-Control-Allow-Origin")).as("the web page can read the answer")
				.containsExactly(ApiGatewayTest.WEB);
		assertThat(refused.headers().firstValue("Access-Control-Expose-Headers")).hasValueSatisfying(
				exposed -> assertThat(exposed).contains("Retry-After"));
		assertThat(SERVICE.received()).hasSize(3);

		assertThat(send("GET", "/api/tasks").statusCode()).as("everything else goes on").isEqualTo(200);
		assertThat(send("GET", "/actuator/health").statusCode()).isEqualTo(200);
	}

	@Test
	void theUsualLimitsLeaveRoomForAnOffice() {
		assertThat(limits.enabled()).isTrue();
		assertThat(limits.rules()).containsOnlyKeys("sign-in", "password-reset", "session", "all");
		assertThat(limits.rules().get("password-reset").limit()).isEqualTo(10);
		assertThat(limits.rules().get("session").limit()).isEqualTo(120);
		assertThat(limits.rules().get("all").limit()).isEqualTo(3000);
		assertThat(limits.rules().get("all").methods()).isEmpty();
	}

	@Test
	void eachRequestIsLoggedWithoutPersonalData(CapturedOutput output) throws Exception {
		HttpResponse<String> response = send("PUT", "/api/tasks/12?q=anna%40example.com", "Authorization", "Bearer abc.def.ghi",
				"X-Request-Id", "request-for-the-log");
		assertThat(response.statusCode()).isEqualTo(200);
		await().untilAsserted(() -> assertThat(output.toString().lines().filter(line -> line.contains("request-for-the-log")))
				.singleElement().asString().contains(" INFO ").containsPattern("PUT /api/tasks/12 answered 200 in \\d+ ms"));
		assertThat(output).doesNotContain("anna", "abc.def.ghi", "127.0.0.1:");
	}
}
