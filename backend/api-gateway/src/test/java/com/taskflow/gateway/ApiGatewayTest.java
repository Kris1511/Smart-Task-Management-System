package com.taskflow.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.jayway.jsonpath.JsonPath;
import com.taskflow.gateway.StubService.Received;

/** The running gateway, over real HTTP, with a stub server in place of each service. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = { "taskflow.gateway.read-timeout=1s", "taskflow.gateway.cors-allowed-origins=" + ApiGatewayTest.WEB })
class ApiGatewayTest {

	static final String WEB = "https://app.example.com";

	private static final Map<String, StubService> SERVICES = new LinkedHashMap<>();

	static {
		for (String name : List.of("auth", "project", "task", "notification")) {
			SERVICES.put(name, new StubService(name));
		}
	}

	@LocalServerPort
	private int port;

	private final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

	@DynamicPropertySource
	static void serviceUrls(DynamicPropertyRegistry registry) {
		SERVICES.forEach((name, stub) -> registry.add("taskflow.gateway.services." + name, stub::url));
	}

	@BeforeEach
	void resetStubs() {
		SERVICES.forEach((name, stub) -> stub.reset(name));
	}

	@AfterAll
	static void closeStubs() {
		SERVICES.values().forEach(StubService::close);
	}

	private HttpRequest.Builder request(String path) {
		return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path));
	}

	private HttpResponse<String> send(HttpRequest.Builder request) throws IOException, InterruptedException {
		return http.send(request.build(), BodyHandlers.ofString());
	}

	private static StubService service(String name) {
		return SERVICES.get(name);
	}

	private static void assertNothingWasForwarded() {
		SERVICES.forEach((name, stub) -> assertThat(stub.received()).as(name).isEmpty());
	}

	private static void assertError(HttpResponse<String> response, int status, String code, String path) {
		assertThat(response.statusCode()).isEqualTo(status);
		assertThat(response.headers().firstValue("Content-Type")).hasValueSatisfying(
				type -> assertThat(type).startsWith("application/json"));
		assertThat((Integer) JsonPath.read(response.body(), "$.status")).isEqualTo(status);
		assertThat((String) JsonPath.read(response.body(), "$.error")).isEqualTo(code);
		assertThat((String) JsonPath.read(response.body(), "$.message")).isNotBlank();
		assertThat((String) JsonPath.read(response.body(), "$.path")).isEqualTo(path);
		assertThat((String) JsonPath.read(response.body(), "$.timestamp")).endsWith("Z");
		assertThat(response.headers().allValues("X-Request-Id"))
				.containsExactly((String) JsonPath.read(response.body(), "$.requestId"));
	}

	// ---- Routing ----

	@ParameterizedTest
	@CsvSource({
			"POST, /api/auth/login, auth", "POST, /api/auth/refresh, auth", "PATCH, /api/auth/me, auth",
			"GET, /api/users, auth", "POST, /api/users/7/password, auth", "GET, /api/directory/users, auth",
			"GET, /api/projects, project", "POST, /api/projects/3/restore, project",
			"DELETE, /api/projects/3/members/9, project",
			"GET, /api/tasks, task", "PATCH, /api/tasks/12/status, task", "GET, /api/tasks/progress, task",
			"GET, /api/dashboard/summary, task", "GET, /api/team, task", "GET, /api/analytics, task",
			"GET, /api/reports/projects, task", "GET, /api/reports/tasks.csv, task",
			"GET, /api/notifications, notification", "PUT, /api/notifications/preferences, notification",
			"GET, /api/audit, notification", "GET, /api/system/status, notification" })
	void eachPathGoesToTheServiceThatOwnsIt(String method, String path, String owner) throws Exception {
		HttpResponse<String> response = send(request(path).method(method, BodyPublishers.noBody()));

		assertThat(response.statusCode()).isEqualTo(200);
		assertThat(response.body()).isEqualTo(owner);
		Received received = service(owner).only();
		assertThat(received.method()).isEqualTo(method);
		assertThat(received.uri()).isEqualTo(path);
		SERVICES.forEach((name, stub) -> assertThat(stub.received()).as(name).hasSize(name.equals(owner) ? 1 : 0));
	}

	/** The gateway does not take uploads apart: the service gets the very same bytes, and more than Spring's usual 1 MB. */
	@ParameterizedTest
	@CsvSource({ "POST, /api/tasks/12/attachments, task", "PUT, /api/projects/3/attachments/9, project" })
	void uploadsPassUnchanged(String method, String path, String owner) throws Exception {
		String body = "--b\r\nContent-Disposition: form-data; name=\"file\"; filename=\"Größe.pdf\"\r\n\r\n%PDF-"
				+ "x".repeat(3_000_000) + "\r\n--b--\r\n";
		assertThat(send(request(path).header("Content-Type", "multipart/form-data; boundary=b")
				.method(method, BodyPublishers.ofString(body))).statusCode()).isEqualTo(200);
		Received received = service(owner).only();
		assertThat(received.body().equals(body)).isTrue();
		MediaType type = MediaType.parseMediaType(received.headers().getFirst("Content-Type"));
		assertThat(type.isCompatibleWith(MediaType.MULTIPART_FORM_DATA)).isTrue();
		assertThat(type.getParameter("boundary")).isEqualTo("b");
	}

	@ParameterizedTest
	@ValueSource(strings = { "/internal/users/lookup", "/internal/projects/visible-ids", "/internal/tasks/due",
			"/internal/notifications/task-events", "/internal/status", "/internal/audit", "/internal/emails/account", "/api/internal/tasks/due", "/api", "/api/unknown", "/api/projectsx",
			"/api/docs", "/api/docs/auth", "/api/docs/ui", "/api/docs/spec", "/api/docs/spec/swagger-config",
			"/actuator", "/actuator/info", "/actuator/env", "/actuator/gateway/routes", "/actuator/beans", "/",
			"/index.html" })
	void anythingElseIsNotFoundAndReachesNoService(String path) throws Exception {
		assertError(send(request(path)), 404, "NOT_FOUND", path);
		assertError(send(request(path).POST(BodyPublishers.ofString("{}"))), 404, "NOT_FOUND", path);
		assertNothingWasForwarded();
	}

	@ParameterizedTest
	@ValueSource(strings = { "/api/projects/../../internal/projects/visible-ids",
			"/api/projects/%2e%2e/%2e%2e/internal/projects/visible-ids", "/api/projects/%2E./internal",
			"/api/projects/..;/..;/internal/projects/visible-ids", "/api/projects;x=1/3", "/api/projects//3",
			"/api/projects/%2Finternal", "/api/projects/%5c..%5cinternal", "/api/projects/%252e%252e/internal",
			"/api/projects/3%00", "//internal/projects/visible-ids", "/api/projects/.hidden" })
	void disguisedPathsAreRefusedAndReachNoService(String path) throws Exception {
		assertThat(send(request(path)).statusCode()).isEqualTo(400);
		assertNothingWasForwarded();
	}

	@Test
	void onlyTheGatewaysOwnHealthIsPublic() throws Exception {
		HttpResponse<String> health = send(request("/actuator/health"));

		assertThat(health.statusCode()).isEqualTo(200);
		assertThat((String) JsonPath.read(health.body(), "$.status")).isEqualTo("UP");
		assertThat(health.body()).doesNotContain("components");
		assertNothingWasForwarded();
	}

	// ---- Requests and answers pass through unchanged ----

	@Test
	void requestsArriveCompleteAtTheService() throws Exception {
		send(request("/api/tasks/12?q=R%26D+caf%C3%A9&status=TODO&status=DONE&sort=dueAt,asc")
				.header("Authorization", "Bearer user-token").header("Cookie", "taskflow_refresh=abc")
				.header("Content-Type", "application/json").PUT(BodyPublishers.ofString("{\"title\":\"Café\"}")));

		Received received = service("task").only();
		URI uri = URI.create(received.uri());
		assertThat(uri.getPath()).isEqualTo("/api/tasks/12");
		assertThat(uri.getRawQuery().split("&")).satisfiesExactlyInAnyOrder(
				q -> assertThat(URLDecoder.decode(q, StandardCharsets.UTF_8)).isEqualTo("q=R&D café"),
				q -> assertThat(q).isEqualTo("status=TODO"), q -> assertThat(q).isEqualTo("status=DONE"),
				q -> assertThat(URLDecoder.decode(q, StandardCharsets.UTF_8)).isEqualTo("sort=dueAt,asc"));
		assertThat(received.body()).isEqualTo("{\"title\":\"Café\"}");
		assertThat(received.headers().get("Authorization")).containsExactly("Bearer user-token");
		assertThat(received.headers().get("Cookie")).containsExactly("taskflow_refresh=abc");
		// The servlet container spells out the charset; for JSON it is always UTF-8.
		assertThat(received.headers().get("Content-Type")).singleElement()
				.satisfies(type -> assertThat(type).isIn("application/json", "application/json;charset=UTF-8"));
	}

	@Test
	void answersReachTheClientComplete() throws Exception {
		service("auth").answerWith(exchange -> {
			exchange.getResponseHeaders().add("Set-Cookie", "taskflow_refresh=new; Path=/api/auth; Secure; HttpOnly; SameSite=Strict");
			exchange.getResponseHeaders().add("Location", "/api/users/9");
			exchange.getResponseHeaders().add("Cache-Control", "no-store");
			StubService.reply(exchange, 201, "{\"id\":9}");
		});
		HttpResponse<String> created = send(request("/api/users").POST(BodyPublishers.ofString("{}")));
		assertThat(created.statusCode()).isEqualTo(201);
		assertThat(created.body()).isEqualTo("{\"id\":9}");
		assertThat(created.headers().allValues("Set-Cookie"))
				.containsExactly("taskflow_refresh=new; Path=/api/auth; Secure; HttpOnly; SameSite=Strict");
		assertThat(created.headers().allValues("Location")).containsExactly("/api/users/9");
		assertThat(created.headers().allValues("Cache-Control")).containsExactly("no-store");

		byte[] file = new byte[200_000];
		for (int i = 0; i < file.length; i++) {
			file[i] = (byte) i;
		}
		service("task").answerWith(exchange -> {
			exchange.getResponseHeaders().add("Content-Type", "text/csv;charset=UTF-8");
			exchange.getResponseHeaders().add("Content-Disposition", "attachment; filename=\"tasks.csv\"");
			exchange.sendResponseHeaders(200, file.length);
			exchange.getResponseBody().write(file);
		});
		HttpResponse<byte[]> download = http.send(request("/api/reports/tasks.csv").build(), BodyHandlers.ofByteArray());
		assertThat(download.body()).isEqualTo(file);
		assertThat(download.headers().allValues("Content-Disposition")).containsExactly("attachment; filename=\"tasks.csv\"");
	}

	@ParameterizedTest
	@ValueSource(ints = { 204, 400, 401, 403, 404, 409, 429, 500, 503 })
	void aServicesOwnAnswerIsPassedOnAsItIs(int status) throws Exception {
		String body = status == 204 ? "" : "{\"error\":\"FROM_SERVICE\"}";
		service("project").answerWith(exchange -> {
			exchange.getResponseHeaders().add("Retry-After", "30");
			StubService.reply(exchange, status, body);
		});

		HttpResponse<String> response = send(request("/api/projects/3").DELETE());

		assertThat(response.statusCode()).isEqualTo(status);
		assertThat(response.body()).isEqualTo(body);
		assertThat(response.headers().firstValue("Retry-After")).hasValue("30");
		service("project").only();   // and never repeated
	}

	// ---- Headers the gateway is responsible for ----

	@Test
	void everyRequestHasOneRequestIdSharedByGatewayAndService() throws Exception {
		HttpResponse<String> generated = send(request("/api/tasks"));
		String id = service("task").only().headers().getFirst("X-Request-Id");
		assertThat(id).hasSizeBetween(8, 64);
		assertThat(generated.headers().allValues("X-Request-Id")).containsExactly(id);

		service("task").reset("task");
		HttpResponse<String> kept = send(request("/api/tasks").header("X-Request-Id", "client-id-12345"));
		assertThat(service("task").only().headers().get("X-Request-Id")).containsExactly("client-id-12345");
		assertThat(kept.headers().allValues("X-Request-Id")).containsExactly("client-id-12345");

		service("task").reset("task");
		send(request("/api/tasks").header("X-Request-Id", "bad id {forged}"));
		assertThat(service("task").only().headers().get("X-Request-Id")).singleElement()
				.satisfies(value -> assertThat(value).matches("[A-Za-z0-9._-]{8,64}"));
	}

	@Test
	void theClientCannotForgeItsAddress() throws Exception {
		send(request("/api/auth/login").header("X-Forwarded-For", "203.0.113.9").header("X-Forwarded-Host", "evil.example")
				.header("X-Forwarded-Proto", "https").header("Forwarded", "for=203.0.113.9")
				.POST(BodyPublishers.ofString("{}")));

		Received received = service("auth").only();
		assertThat(received.headers().get("X-Forwarded-For")).containsExactly("127.0.0.1");
		assertThat(received.headers()).doesNotContainKeys("X-forwarded-host", "X-forwarded-proto", "Forwarded");
	}

	// ---- Cross-origin rules ----

	@Test
	void theWebAppsOriginMayUseTheApi() throws Exception {
		HttpResponse<String> preflight = send(request("/api/tasks/12/status").header("Origin", WEB)
				.header("Access-Control-Request-Method", "PATCH")
				.header("Access-Control-Request-Headers", "authorization,content-type")
				.method("OPTIONS", BodyPublishers.noBody()));
		assertThat(preflight.statusCode()).isEqualTo(200);
		assertThat(preflight.headers().allValues("Access-Control-Allow-Origin")).containsExactly(WEB);
		assertThat(preflight.headers().allValues("Access-Control-Allow-Credentials")).containsExactly("true");
		assertThat(preflight.headers().firstValue("Access-Control-Allow-Methods")).hasValueSatisfying(
				methods -> assertThat(methods).contains("PATCH"));
		assertNothingWasForwarded();

		HttpResponse<String> actual = send(request("/api/tasks").header("Origin", WEB));
		assertThat(actual.statusCode()).isEqualTo(200);
		assertThat(actual.headers().allValues("Access-Control-Allow-Origin")).containsExactly(WEB);
		assertThat(actual.headers().firstValue("Access-Control-Expose-Headers")).hasValueSatisfying(
				exposed -> assertThat(exposed).contains("Content-Disposition"));
	}

	@Test
	void otherOriginsAreRefusedBeforeAnyServiceIsAsked() throws Exception {
		for (String origin : List.of("https://evil.example", "http://app.example.com", "null")) {
			HttpResponse<String> response = send(request("/api/auth/refresh").header("Origin", origin)
					.POST(BodyPublishers.noBody()));
			assertThat(response.statusCode()).as(origin).isEqualTo(403);
			assertThat(response.headers().firstValue("Access-Control-Allow-Origin")).as(origin).isEmpty();
		}
		assertNothingWasForwarded();
	}

	// ---- A service that does not answer ----

	@Test
	void aSlowServiceGivesATimeoutAndIsAskedOnlyOnce() throws Exception {
		CountDownLatch release = new CountDownLatch(1);
		service("task").answerWith(exchange -> {
			try {
				release.await(20, TimeUnit.SECONDS);
			}
			catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
			}
		});
		try {
			HttpResponse<String> response = send(request("/api/tasks").header("Origin", WEB).POST(BodyPublishers.ofString("{}")));

			assertError(response, 504, "GATEWAY_TIMEOUT", "/api/tasks");
			assertThat((String) JsonPath.read(response.body(), "$.message")).contains("check whether it was saved");
			assertThat(response.headers().allValues("Access-Control-Allow-Origin")).containsExactly(WEB);
			service("task").only();
			assertThat(send(request("/api/projects")).statusCode()).isEqualTo(200);   // the others are not affected
		}
		finally {
			release.countDown();
		}
	}

	@Test
	void aDroppedConnectionIsNotReportedAsNothingHappened() throws Exception {
		service("project").answerWith(exchange -> {
		});   // closed without an answer

		assertError(send(request("/api/projects").POST(BodyPublishers.ofString("{}"))), 504, "GATEWAY_TIMEOUT", "/api/projects");
		service("project").only();
	}

	@Test
	void aStoppedServiceGives503AndRecovers() throws Exception {
		URI url = service("notification").url();
		service("notification").close();
		assertError(send(request("/api/notifications")), 503, "SERVICE_UNAVAILABLE", "/api/notifications");
		assertThat(send(request("/api/tasks")).statusCode()).isEqualTo(200);

		StubService restarted = StubService.restart("notification", url);
		SERVICES.put("notification", restarted);
		assertThat(send(request("/api/notifications")).body()).isEqualTo("notification");
	}
}
