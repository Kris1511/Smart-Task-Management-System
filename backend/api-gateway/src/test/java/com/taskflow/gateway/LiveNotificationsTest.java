package com.taskflow.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse.BodyHandlers;
import java.net.http.WebSocket;
import java.net.http.WebSocketHandshakeException;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import org.apache.tomcat.websocket.server.WsSci;

/** The one WebSocket the gateway passes on, with a real WebSocket server standing in for the notification service. */
@SpringBootTest(classes = ApiGatewayApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
		"taskflow.gateway.cors-allowed-origins=" + LiveNotificationsTest.WEB, "taskflow.gateway.services.auth=http://127.0.0.1:1",
		"taskflow.gateway.services.project=http://127.0.0.1:1", "taskflow.gateway.services.task=http://127.0.0.1:1" })
@Timeout(60)
class LiveNotificationsTest {

	static final String WEB = "https://app.example.com";

	private static final BlockingQueue<HttpHeaders> HANDSHAKES = new LinkedBlockingQueue<>();
	private static final BlockingQueue<Integer> CLOSED = new LinkedBlockingQueue<>();
	private static final ConfigurableApplicationContext SERVICE = new SpringApplicationBuilder(NotificationService.class)
			.properties("server.port=0", "spring.config.location=optional:classpath:/none/").run();

	@LocalServerPort
	private int port;

	private final HttpClient http = HttpClient.newHttpClient();

	@DynamicPropertySource
	static void serviceUrl(DynamicPropertyRegistry registry) {
		int servicePort = ((ServletWebServerApplicationContext) SERVICE).getWebServer().getPort();
		registry.add("taskflow.gateway.services.notification", () -> "http://127.0.0.1:" + servicePort);
	}

	@AfterAll
	static void stopService() {
		SERVICE.close();
	}

	@BeforeEach
	void forget() {
		HANDSHAKES.clear();
		CLOSED.clear();
	}

	/** Repeats every message; "bye" makes it close the connection with a code of its own. Deliberately not a Spring Boot app. */
	@Configuration(proxyBeanMethods = false)
	@EnableWebMvc
	@EnableWebSocket
	static class NotificationService implements WebSocketConfigurer {

		@Bean
		TomcatServletWebServerFactory webServer() {
			TomcatServletWebServerFactory tomcat = new TomcatServletWebServerFactory(0);
			tomcat.addContextCustomizers(context -> context.addServletContainerInitializer(new WsSci(), null));
			return tomcat;
		}

		@Bean
		DispatcherServlet dispatcherServlet() {
			return new DispatcherServlet();
		}

		@Override
		public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
			registry.addHandler(new TextWebSocketHandler() {
				@Override
				public void afterConnectionEstablished(WebSocketSession session) {
					HANDSHAKES.add(session.getHandshakeHeaders());
				}

				@Override
				protected void handleTextMessage(WebSocketSession session, TextMessage message) throws IOException {
					if (message.getPayload().equals("bye")) {
						session.close(new CloseStatus(4401, "Sign-in required"));
					}
					else {
						session.sendMessage(message);
					}
				}

				@Override
				public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
					CLOSED.add(status.getCode());
				}
			}, "/api/notifications/live").setAllowedOriginPatterns("*");
		}
	}

	private static final class Client implements WebSocket.Listener {

		private final BlockingQueue<String> messages = new LinkedBlockingQueue<>();
		private final CompletableFuture<Integer> closed = new CompletableFuture<>();

		@Override
		public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
			messages.add(data.toString());
			webSocket.request(1);
			return null;
		}

		@Override
		public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
			closed.complete(statusCode);
			return null;
		}
	}

	private WebSocket connect(String path, String origin, Client client) {
		WebSocket.Builder builder = http.newWebSocketBuilder().header("X-Forwarded-For", "203.0.113.9");
		if (origin != null) {
			builder.header("Origin", origin);
		}
		return builder.buildAsync(URI.create("ws://127.0.0.1:" + port + path), client).join();
	}

	@Test
	void messagesAndTheEndTravelInBothDirections() throws Exception {
		Client client = new Client();
		WebSocket socket = connect("/api/notifications/live", WEB, client);
		socket.sendText("{\"text\":\"Größe 😀\"}", true).join();
		assertThat(client.messages.poll(10, TimeUnit.SECONDS)).isEqualTo("{\"text\":\"Größe 😀\"}");

		HttpHeaders handshake = HANDSHAKES.poll(10, TimeUnit.SECONDS);
		assertThat(handshake.getFirst("X-Request-Id")).hasSizeBetween(8, 64);
		assertThat(handshake.get("X-Forwarded-For")).containsExactly("127.0.0.1"); // not what the client claims

		// The service's own code reaches the web app, which decides by it whether to sign in again.
		socket.sendText("bye", true).join();
		assertThat(client.closed.get(10, TimeUnit.SECONDS)).isEqualTo(4401);

		CLOSED.clear();
		connect("/api/notifications/live", null, new Client()).sendClose(WebSocket.NORMAL_CLOSURE, "").join();
		assertThat(CLOSED.poll(10, TimeUnit.SECONDS)).isEqualTo(1000);
	}

	@Test
	void otherWebPagesCannotConnect() {
		for (String origin : List.of("https://evil.example", "http://app.example.com", "null")) {
			assertThatThrownBy(() -> connect("/api/notifications/live", origin, new Client())).as(origin)
					.isInstanceOfSatisfying(CompletionException.class, e -> assertThat(e.getCause())
							.isInstanceOfSatisfying(WebSocketHandshakeException.class,
									refused -> assertThat(refused.getResponse().statusCode()).isEqualTo(403)));
		}
		assertThat(HANDSHAKES).isEmpty();
	}

	@Test
	void noOtherPathIsPassedOnAsAWebSocket() throws Exception {
		for (String path : List.of("/api/notifications", "/api/tasks", "/internal/notifications/task-events", "/live")) {
			assertThatThrownBy(() -> connect(path, WEB, new Client())).as(path).isInstanceOf(CompletionException.class);
		}
		assertThat(HANDSHAKES).isEmpty();
		// And an ordinary request to the path is answered by the service like any other.
		assertThat(http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/notifications/live")).build(),
				BodyHandlers.ofString()).statusCode()).isEqualTo(400);
	}
}
