package com.taskflow.notification.live;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import com.jayway.jsonpath.JsonPath;
import com.taskflow.common.security.RevokedSessions;
import com.taskflow.common.security.Role;
import com.taskflow.support.IntegrationTestSupport;
import com.taskflow.testsupport.TestAccessTokens;
import com.taskflow.testsupport.TestUser;

/** Real WebSocket connections against the running service: who gets in, and who hears of what. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
		"taskflow.notifications.live.sign-in-timeout=1500ms", "taskflow.notifications.live.check-interval=100ms",
		"taskflow.notifications.live.ping-interval=300ms", "taskflow.notifications.live.max-per-user=2" })
@Timeout(60)
class LiveConnectionTest extends IntegrationTestSupport {

	private static final Duration LONG = Duration.ofMinutes(15);

	@LocalServerPort
	private int port;

	/** Without Redis there would be none. */
	@MockitoBean
	private RevokedSessions revokedSessions;

	private final HttpClient http = HttpClient.newHttpClient();
	private final List<Client> clients = new ArrayList<>();

	private TestUser pm;
	private TestUser employee;

	@BeforeEach
	void seed() {
		pm = createUser(Role.PROJECT_MANAGER);
		employee = createUser(Role.EMPLOYEE);
	}

	@AfterEach
	void disconnect() {
		clients.forEach(c -> c.socket.abort());
	}

	/** A web app: remembers what it was sent and how the connection ended. */
	private static final class Client implements WebSocket.Listener {

		private final List<String> messages = new CopyOnWriteArrayList<>();
		private final CompletableFuture<Integer> closed = new CompletableFuture<>();
		private final StringBuilder partial = new StringBuilder();
		private WebSocket socket;

		@Override
		public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
			partial.append(data);
			if (last) {
				messages.add(partial.toString());
				partial.setLength(0);
			}
			webSocket.request(1);
			return null;
		}

		@Override
		public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
			closed.complete(statusCode);
			return null;
		}

		@Override
		public void onError(WebSocket webSocket, Throwable error) {
			closed.completeExceptionally(error);
		}

		void say(String text) {
			socket.sendText(text, true).join();
		}

		void signIn(String token) {
			say("{\"type\":\"sign-in\",\"token\":\"" + token + "\"}");
		}

		List<String> ofType(String type) {
			return messages.stream().filter(m -> type.equals(JsonPath.read(m, "$.type"))).toList();
		}

		/** The {@code count}th message of the type. */
		String await(String type, int count) {
			org.awaitility.Awaitility.await().atMost(Duration.ofSeconds(10)).pollInterval(Duration.ofMillis(10))
					.untilAsserted(() -> assertThat(ofType(type)).as("%s in %s", type, messages).hasSizeGreaterThanOrEqualTo(count));
			return ofType(type).get(count - 1);
		}

		int closeCode() throws Exception {
			return closed.get(10, TimeUnit.SECONDS);
		}
	}

	private Client connect() {
		Client client = new Client();
		client.socket = http.newWebSocketBuilder().buildAsync(URI.create("ws://localhost:" + port + LiveConfig.PATH), client).join();
		clients.add(client);
		return client;
	}

	private String token(TestUser user, Duration lifetime) {
		return TestAccessTokens.token(security, user.getId(), user.getRole(), lifetime);
	}

	private Client signedIn(TestUser user) {
		Client client = connect();
		client.signIn(token(user, LONG));
		client.await("ready", 1);
		return client;
	}

	@Test
	void aNewNotificationArrivesAtOnceAndOnlyAtItsRecipient() throws Exception {
		send(assigned(newTaskId(), "Before", pm, employee));
		Client phone = connect();
		phone.signIn(token(employee, LONG));
		assertThat((Integer) JsonPath.read(phone.await("ready", 1), "$.unreadCount")).isEqualTo(1);
		Client laptop = signedIn(employee);
		Client other = signedIn(pm);
		Client admin = signedIn(createUser(Role.ADMIN));

		long taskId = newTaskId();
		send(assigned(taskId, "Größe “prüfen” 😀", pm, employee));

		for (Client client : List.of(phone, laptop)) {
			String message = client.await("notification", 1);
			assertThat((Integer) JsonPath.read(message, "$.unreadCount")).isEqualTo(2);
			assertThat((String) JsonPath.read(message, "$.notification.type")).isEqualTo("TASK_ASSIGNED");
			assertThat((String) JsonPath.read(message, "$.notification.message")).contains("“Größe “prüfen” 😀”");
			assertThat(((Number) JsonPath.read(message, "$.notification.referenceId")).longValue()).isEqualTo(taskId);
			assertThat(message).doesNotContain("projectId");
		}
		// One thread sends everything in order: after two more pings the notification would have been there.
		for (Client client : List.of(other, admin)) {
			client.await("ping", client.ofType("ping").size() + 2);
			assertThat(client.ofType("notification")).isEmpty();
		}
	}

	@Test
	void nothingIsSentWithoutAValidTokenAndTheConnectionEnds() throws Exception {
		Client silent = connect();
		send(assigned(newTaskId(), "Secret", pm, employee));
		assertThat(silent.closeCode()).isEqualTo(4401);
		assertThat(silent.messages).isEmpty();

		String valid = token(employee, LONG);
		String forged = valid.substring(0, valid.length() - 6) + "AAAAAA";
		for (String token : List.of("nonsense", forged, token(employee, Duration.ofMinutes(-5)), serviceTokens.token())) {
			Client client = connect();
			client.signIn(token);
			assertThat(client.closeCode()).as(token).isEqualTo(4401);
			assertThat(client.messages).isEmpty();
		}
	}

	@Test
	void anythingButASignInEndsTheConnection() throws Exception {
		for (String text : List.of("hello", "[]", "null", "{}", "{\"type\":\"sign-in\"}", "{\"type\":\"subscribe\",\"token\":\"x\"}")) {
			Client client = connect();
			client.say(text);
			assertThat(client.closeCode()).as(text).isEqualTo(1008);
		}
		Client flood = connect();
		flood.say("x".repeat(5000));
		assertThat(flood.closeCode()).isEqualTo(1009); // too big
	}

	@Test
	void theConnectionEndsWithTheTokenUnlessThereIsANewOne() throws Exception {
		Client client = connect();
		client.signIn(token(employee, Duration.ofSeconds(2)));
		client.await("ready", 1);
		Client extended = connect();
		extended.signIn(token(employee, Duration.ofSeconds(2)));
		extended.signIn(token(employee, LONG));
		extended.await("ready", 2);

		assertThat(client.closeCode()).isEqualTo(4401);
		assertThat(extended.closed).isNotDone();

		// It stays the connection of the same person.
		extended.signIn(token(pm, LONG));
		assertThat(extended.closeCode()).isEqualTo(1008);
	}

	@Test
	void theConnectionEndsWithTheSession() throws Exception {
		Client ended = connect();
		ended.signIn(TestAccessTokens.token(security, employee.getId(), employee.getRole(), "session-1", LONG));
		ended.await("ready", 1);
		Client other = connect();
		other.signIn(TestAccessTokens.token(security, employee.getId(), employee.getRole(), "session-2", LONG));
		other.await("ready", 1);

		when(revokedSessions.contains("session-1")).thenReturn(true);
		when(revokedSessions.among(argThat(ids -> ids != null && ids.contains("session-1")))).thenReturn(Set.of("session-1"));

		assertThat(ended.closeCode()).isEqualTo(4401);
		other.await("ping", other.ofType("ping").size() + 2);
		assertThat(other.closed).isNotDone();
		Client again = connect();
		again.signIn(TestAccessTokens.token(security, employee.getId(), employee.getRole(), "session-1", LONG));
		assertThat(again.closeCode()).isEqualTo(4401);
	}

	@Test
	void onePersonCannotOpenConnectionsWithoutLimit() throws Exception {
		Client first = signedIn(employee);
		signedIn(employee);
		Client third = connect();
		third.signIn(token(employee, LONG));
		assertThat(third.closeCode()).isEqualTo(4429);

		first.socket.sendClose(WebSocket.NORMAL_CLOSURE, "").join();
		first.closeCode();
		await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(signedIn(employee).messages).isNotEmpty());
	}

	@Test
	void changesOfAProjectAreSignalledToThePeopleWhoMaySeeItNow() throws Exception {
		TestUser outsider = createUser(Role.PROJECT_MANAGER);
		Client member = signedIn(employee);
		Client admin = signedIn(createUser(Role.ADMIN));
		Client foreign = signedIn(outsider);
		when(projects.memberUserIds(anyCollection())).thenReturn(Set.of(employee.getId(), pm.getId()));

		projectChanged(77);
		for (Client client : List.of(member, admin)) {
			// The signal says where to look, not what happened.
			assertThat(client.await("project-changed", 1)).isEqualTo("{\"type\":\"project-changed\",\"projectId\":77}");
		}

		// Removed from the project while the connection stays open.
		when(projects.memberUserIds(anyCollection())).thenReturn(Set.of(pm.getId()));
		projectChanged(77);
		admin.await("project-changed", 2);
		member.await("ping", member.ofType("ping").size() + 2);
		assertThat(member.ofType("project-changed")).hasSize(1);
		assertThat(foreign.ofType("project-changed")).isEmpty();
	}

	@Test
	void readingInOneTabUpdatesTheOther() throws Exception {
		send(assigned(newTaskId(), "One", pm, employee));
		send(assigned(newTaskId(), "Two", pm, employee));
		long id = jdbc.queryForObject("SELECT MIN(id) FROM notifications WHERE recipient_user_id = ?", Long.class, employee.getId());
		Client tab = signedIn(employee);

		mvc.perform(as(employee, patch("/api/notifications/" + id + "/read"))).andExpect(status().isOk());
		assertThat((Integer) JsonPath.read(tab.await("unread-count", 1), "$.unreadCount")).isEqualTo(1);
		mvc.perform(as(employee, patch("/api/notifications/" + id + "/unread"))).andExpect(status().isOk());
		assertThat((Integer) JsonPath.read(tab.await("unread-count", 2), "$.unreadCount")).isEqualTo(2);
		mvc.perform(as(employee, post("/api/notifications/read-all"))).andExpect(status().isOk());
		assertThat((Integer) JsonPath.read(tab.await("unread-count", 3), "$.unreadCount")).isZero();
	}

	private void projectChanged(long projectId) throws Exception {
		mvc.perform(post("/internal/notifications/project-changes/" + projectId)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + serviceTokens.token())).andExpect(status().isNoContent());
	}
}
