package com.taskflow.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.util.List;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.jayway.jsonpath.JsonPath;

/** The page that describes the API, when it is switched on. {@link ApiGatewayTest} runs without it. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "API_DOCS_ENABLED=true")
class ApiDocsPageTest {

	private static final StubService SERVICE = new StubService("description");

	@LocalServerPort
	private int port;

	private final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).followRedirects(HttpClient.Redirect.NORMAL).build();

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

	private HttpResponse<String> get(String path) throws Exception {
		return http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).build(), BodyHandlers.ofString());
	}

	@Test
	void thePageOpensWithAllItsFiles() throws Exception {
		HttpResponse<String> page = get("/api/docs");
		assertThat(page.statusCode()).isEqualTo(200);
		assertThat(page.uri().getPath()).startsWith("/api/docs/");
		assertThat(page.body()).contains("swagger-ui");
		String folder = page.uri().getPath().substring(0, page.uri().getPath().lastIndexOf('/') + 1);
		for (String file : List.of("swagger-ui.css", "swagger-ui-bundle.js", "swagger-initializer.js")) {
			assertThat(get(folder + file).statusCode()).as(file).isEqualTo(200);
		}
		assertThat(get(folder + "swagger-initializer.js").body()).contains("/api/docs/spec/swagger-config");

		String config = get("/api/docs/spec/swagger-config").body();
		assertThat(JsonPath.<List<String>>read(config, "$.urls[*].url")).containsExactlyInAnyOrder("/api/docs/auth", "/api/docs/project",
				"/api/docs/task", "/api/docs/notification");
	}

	@ParameterizedTest
	@ValueSource(strings = { "auth", "project", "task", "notification" })
	void theDescriptionsComeFromTheServices(String service) throws Exception {
		SERVICE.reset("description");
		assertThat(get("/api/docs/" + service).body()).isEqualTo("description");
		assertThat(SERVICE.only().uri()).isEqualTo("/v3/api-docs");
	}

	@Test
	void everythingElseStaysClosed() throws Exception {
		SERVICE.reset("description");
		for (String path : List.of("/api/docs/other", "/api/unknown", "/v3/api-docs", "/swagger-ui/index.html", "/internal/status", "/actuator/env")) {
			assertThat(get(path).statusCode()).as(path).isEqualTo(404);
		}
		assertThat(SERVICE.received()).isEmpty();
	}
}
