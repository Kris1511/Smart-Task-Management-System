package com.taskflow.common.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import javax.crypto.SecretKey;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.RestClient;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.taskflow.common.error.Exceptions.ServiceUnavailableException;
import com.taskflow.common.security.JwtConfig;
import com.taskflow.common.web.CorrelationIdFilter;

import tools.jackson.databind.json.JsonMapper;

/** Real HTTP against a local server: timeouts, bounded retries and how each answer is mapped. */
class ServiceClientTest {

	private static final Duration BACKOFF = Duration.ofMillis(10);

	private final SecretKey key = JwtConfig.hmacKey(InternalTokenServiceTest.randomSecret(), "p", "INTERNAL_TOKEN_SECRET");
	private final InternalTokenService tokens = new InternalTokenService(key, "test-service", Duration.ofSeconds(60),
			Clock.systemUTC());
	private final List<Duration> pauses = new CopyOnWriteArrayList<>();
	private final Map<String, AtomicInteger> hits = new ConcurrentHashMap<>();
	private final List<Map<String, String>> received = new CopyOnWriteArrayList<>();

	private HttpServer server;
	private ExecutorService executor;
	private int closedPort;
	private ServiceClients clients;

	record Probe(String value) {
	}

	@BeforeEach
	void start() throws IOException {
		server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		executor = Executors.newCachedThreadPool();
		server.setExecutor(executor);
		server.createContext("/", this::handle);
		server.start();
		try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
			closedPort = socket.getLocalPort();
		}
		// As in production. A shorter limit would also hit ordinary answers on a slow machine; only the timeout test sets one.
		clients = clientsWithReadTimeout(Duration.ofSeconds(5));
	}

	private ServiceClients clientsWithReadTimeout(Duration readTimeout) {
		InternalCallProperties properties = new InternalCallProperties("unused-here", Duration.ofSeconds(60),
				Duration.ofSeconds(2), readTimeout, 2, BACKOFF,
				Map.of("probe", URI.create("http://127.0.0.1:" + server.getAddress().getPort()),
						"down", URI.create("http://127.0.0.1:" + closedPort)));
		return new ServiceClients(RestClient.builder(), properties, tokens, JsonMapper.builder().build(), pauses::add);
	}

	@AfterEach
	void stop() {
		MDC.clear();
		server.stop(0);
		executor.shutdownNow();
	}

	@Test
	void readReturnsTheBodyAndSendsServiceTokenAndRequestId() {
		MDC.put(CorrelationIdFilter.MDC_KEY, "req-12345678");

		Probe probe = clients.forService("probe").read(rest -> rest.get().uri("/ok").retrieve().body(Probe.class));

		assertThat(probe).isEqualTo(new Probe("hi"));
		Map<String, String> headers = received.get(0);
		assertThat(headers.get("x-request-id")).isEqualTo("req-12345678");
		String bearer = headers.get("authorization");
		assertThat(bearer).startsWith("Bearer ");
		assertThat(InternalTokenService.decoder(key).decode(bearer.substring(7)).getSubject()).isEqualTo("test-service");
	}

	@Test
	void readIsRetriedOnUnavailableAndSucceeds() {
		Probe probe = clients.forService("probe").read(rest -> rest.get().uri("/flaky").retrieve().body(Probe.class));

		assertThat(probe).isEqualTo(new Probe("recovered"));
		assertThat(hits("/flaky")).isEqualTo(3);
		assertThat(pauses).containsExactly(BACKOFF, BACKOFF.multipliedBy(2));
	}

	@Test
	void readGivesUpAfterTwoRetries() {
		ServiceClient client = clients.forService("probe");

		assertThatThrownBy(() -> client.read(rest -> rest.get().uri("/unavailable").retrieve().body(Probe.class)))
				.isInstanceOf(ServiceUnavailableException.class);
		assertThat(hits("/unavailable")).isEqualTo(3);
	}

	@Test
	void writeThatReachedTheServiceIsNeverRepeated() {
		ServiceClient client = clients.forService("probe");

		assertThatThrownBy(() -> client.write(rest -> rest.post().uri("/unavailable").body(new Probe("x"))
				.retrieve().toBodilessEntity()))
				.isInstanceOf(ServiceUnavailableException.class);
		assertThat(hits("/unavailable")).isEqualTo(1);
		assertThat(pauses).isEmpty();
	}

	@Test
	void internalServerErrorIsNotRetried() {
		ServiceClient client = clients.forService("probe");

		assertThatThrownBy(() -> client.read(rest -> rest.get().uri("/broken").retrieve().body(Probe.class)))
				.isInstanceOf(ServiceUnavailableException.class);
		assertThat(hits("/broken")).isEqualTo(1);
	}

	@Test
	void unreachableServiceIsRetriedForReadsAndWritesThenUnavailable() {
		ServiceClient client = clients.forService("down");

		assertThatThrownBy(() -> client.read(rest -> rest.get().uri("/ok").retrieve().body(Probe.class)))
				.isInstanceOf(ServiceUnavailableException.class);
		assertThat(pauses).hasSize(2);
		pauses.clear();
		// Connection refused: the request never arrived, so even a write may be repeated.
		assertThatThrownBy(() -> client.write(rest -> rest.post().uri("/ok").body(new Probe("x")).retrieve()
				.toBodilessEntity()))
				.isInstanceOf(ServiceUnavailableException.class);
		assertThat(pauses).hasSize(2);
	}

	@Test
	void readTimeoutIsUnavailableAndNotRetried() {
		// The first request of all is slow; without this one the short limit could end before the server sees the request.
		clients.forService("probe").read(rest -> rest.get().uri("/ok").retrieve().body(Probe.class));
		ServiceClient client = clientsWithReadTimeout(Duration.ofMillis(300)).forService("probe");

		assertThatThrownBy(() -> client.read(rest -> rest.get().uri("/slow").retrieve().body(Probe.class)))
				.isInstanceOf(ServiceUnavailableException.class);
		assertThat(hits("/slow")).isEqualTo(1);
		assertThat(pauses).isEmpty();
	}

	@Test
	void expectedErrorsArePassedOnUnchanged() {
		ServiceClient client = clients.forService("probe");

		assertThatThrownBy(() -> client.read(rest -> rest.get().uri("/missing").retrieve().body(Probe.class)))
				.isInstanceOfSatisfying(RemoteApiException.class, ex -> {
					assertThat(ex.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
					assertThat(ex.getCode()).isEqualTo("NOT_FOUND");
					assertThat(ex.getMessage()).isEqualTo("Project not found.");
				});
		assertThatThrownBy(() -> client.write(rest -> rest.post().uri("/invalid").body(new Probe("")).retrieve()
				.toBodilessEntity()))
				.isInstanceOfSatisfying(RemoteApiException.class, ex -> {
					assertThat(ex.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
					assertThat(ex.getCode()).isEqualTo("VALIDATION_FAILED");
					assertThat(ex.getFieldErrors()).singleElement()
							.satisfies(field -> assertThat(field.field()).isEqualTo("value"));
				});
		assertThat(hits("/missing")).isEqualTo(1);
		assertThat(pauses).isEmpty();
	}

	@Test
	void rejectedServiceTokenOrUnknownErrorBodyIsUnavailableNotPassedOn() {
		ServiceClient client = clients.forService("probe");

		// A 401 here means our service token was refused: a configuration fault, not the user's.
		assertThatThrownBy(() -> client.read(rest -> rest.get().uri("/unauthorized").retrieve().body(Probe.class)))
				.isInstanceOf(ServiceUnavailableException.class);
		assertThatThrownBy(() -> client.read(rest -> rest.get().uri("/html-error").retrieve().body(Probe.class)))
				.isInstanceOf(ServiceUnavailableException.class);
	}

	@Test
	void misconfiguredClientFailsAtCreation() {
		ServiceClients withoutSecret = new ServiceClients(RestClient.builder(),
				new InternalCallProperties(null, Duration.ofSeconds(60), Duration.ofSeconds(2), Duration.ofSeconds(5), 2,
						BACKOFF, Map.of("probe", URI.create("http://127.0.0.1:1"))),
				InternalTokenService.disabled("test-service"), JsonMapper.builder().build(), pauses::add);

		assertThatThrownBy(() -> withoutSecret.forService("probe")).isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("INTERNAL_TOKEN_SECRET");
		assertThatThrownBy(() -> clients.forService("nowhere")).isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("taskflow.internal.services.nowhere");
	}

	private int hits(String path) {
		AtomicInteger count = hits.get(path);
		return count == null ? 0 : count.get();
	}

	private void handle(HttpExchange exchange) throws IOException {
		String path = exchange.getRequestURI().getPath();
		int hit = hits.computeIfAbsent(path, p -> new AtomicInteger()).incrementAndGet();
		Map<String, String> headers = new ConcurrentHashMap<>();
		exchange.getRequestHeaders().forEach((name, values) -> headers.put(name.toLowerCase(), values.get(0)));
		received.add(headers);
		exchange.getRequestBody().readAllBytes();
		switch (path) {
			case "/ok" -> respond(exchange, 200, "{\"value\":\"hi\"}");
			case "/flaky" -> respond(exchange, hit < 3 ? 503 : 200, hit < 3 ? "" : "{\"value\":\"recovered\"}");
			case "/unavailable" -> respond(exchange, 503, "");
			case "/broken" -> respond(exchange, 500, "{\"status\":500,\"error\":\"INTERNAL_ERROR\",\"message\":\"x\"}");
			case "/slow" -> {
				sleep(Duration.ofMillis(1500));
				respond(exchange, 200, "{\"value\":\"late\"}");
			}
			case "/missing" -> respond(exchange, 404,
					"{\"status\":404,\"error\":\"NOT_FOUND\",\"message\":\"Project not found.\",\"path\":\"/internal/x\"}");
			case "/invalid" -> respond(exchange, 400, "{\"status\":400,\"error\":\"VALIDATION_FAILED\","
					+ "\"message\":\"Some fields are invalid.\",\"fieldErrors\":[{\"field\":\"value\",\"message\":\"must not be blank\"}]}");
			case "/unauthorized" -> respond(exchange, 401,
					"{\"status\":401,\"error\":\"UNAUTHORIZED\",\"message\":\"A valid service token is required.\"}");
			case "/html-error" -> respond(exchange, 404, "<html>not found</html>", "text/html");
			default -> respond(exchange, 404, "");
		}
	}

	private static void respond(HttpExchange exchange, int status, String body) throws IOException {
		respond(exchange, status, body, "application/json");
	}

	private static void respond(HttpExchange exchange, int status, String body, String contentType) throws IOException {
		byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
		exchange.getResponseHeaders().set("Content-Type", contentType);
		exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
		if (bytes.length > 0) {
			exchange.getResponseBody().write(bytes);
		}
		exchange.close();
	}

	private static void sleep(Duration duration) {
		try {
			Thread.sleep(duration.toMillis());
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
		}
	}
}
