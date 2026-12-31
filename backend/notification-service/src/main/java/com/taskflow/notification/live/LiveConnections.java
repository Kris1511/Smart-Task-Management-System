package com.taskflow.notification.live;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.scheduling.concurrent.CustomizableThreadFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import com.taskflow.common.security.CurrentUser;
import com.taskflow.common.security.RevokedSessions;

import tools.jackson.databind.json.JsonMapper;

/**
 * The open WebSocket connections and whose they are. A connection gets nothing before it has shown a valid access
 * token. It ends when that token does unless it shows a new one, and soon after the person's session has ended.
 *
 * <p>One background thread does all the sending, so nobody else waits for a slow connection and messages keep their
 * order. Kept in memory: with several instances of this service, each one only reaches its own connections, and the
 * others' people see the news when their web app asks the next time.
 */
@Component
public class LiveConnections implements DisposableBean {

	/** No valid access token. The web app gets a new one and connects again. */
	static final CloseStatus SIGN_IN_REQUIRED = new CloseStatus(4401, "Sign-in required");
	static final CloseStatus TOO_MANY = new CloseStatus(4429, "Too many connections");

	private static final Logger log = LoggerFactory.getLogger(LiveConnections.class);
	private static final int QUEUE_LIMIT = 5000;
	/** Tomcat's own setting: how long one send may take, in milliseconds. Its default is 20 seconds. */
	private static final String SEND_TIMEOUT = "org.apache.tomcat.websocket.BLOCKING_SEND_TIMEOUT";

	private final Map<String, Connection> connections = new ConcurrentHashMap<>();
	private final LiveProperties settings;
	private final RevokedSessions revokedSessions;
	private final JsonMapper json;
	private final Clock clock;
	private final ScheduledThreadPoolExecutor worker = new ScheduledThreadPoolExecutor(1, new CustomizableThreadFactory("live-"));

	private static final class Connection {

		private final WebSocketSession session;
		private volatile CurrentUser user;    // null until signed in
		private volatile Instant validUntil;  // the time to sign in, afterwards the end of the token
		private volatile String userSession;  // null if the token names none

		private Connection(WebSocketSession session, Instant validUntil) {
			this.session = session;
			this.validUntil = validUntil;
		}
	}

	public LiveConnections(LiveProperties settings, RevokedSessions revokedSessions, JsonMapper json, Clock clock) {
		this.settings = settings;
		this.revokedSessions = revokedSessions;
		this.json = json;
		this.clock = clock;
		worker.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
		repeat(this::closeExpired, settings.checkInterval().toMillis());
		repeat(() -> deliver(c -> c.user != null, LiveMessage.ping()), settings.pingInterval().toMillis());
	}

	/** False if there are too many already. */
	boolean open(WebSocketSession session) {
		if (connections.size() >= settings.maxConnections()) {
			log.warn("Refused a live connection: {} are open already", connections.size());
			return false;
		}
		session.getAttributes().put(SEND_TIMEOUT, 5000L);
		connections.put(session.getId(), new Connection(session, Instant.now(clock).plus(settings.signInTimeout())));
		return true;
	}

	/**
	 * Connects the session with the person, or extends it if they are signed in already.
	 *
	 * @return why it was refused, or null
	 */
	synchronized CloseStatus signIn(WebSocketSession session, CurrentUser user, String userSession, Instant tokenExpiry) {
		Connection connection = connections.get(session.getId());
		if (connection == null) {
			return CloseStatus.NORMAL; // closed in the meantime
		}
		if (connection.user != null && connection.user.id() != user.id()) {
			return CloseStatus.POLICY_VIOLATION;
		}
		if (connection.user == null && countOf(user.id()) >= settings.maxPerUser()) {
			return TOO_MANY;
		}
		connection.user = user;
		connection.userSession = userSession;
		connection.validUntil = tokenExpiry;
		return null;
	}

	void closed(WebSocketSession session) {
		connections.remove(session.getId());
	}

	public boolean isConnected(long userId) {
		return connections.values().stream().anyMatch(c -> isUser(c, userId));
	}

	/** How many connections belong to somebody who is signed in. */
	public int count() {
		return (int) connections.values().stream().filter(c -> c.user != null).count();
	}

	public boolean isAnyoneConnected() {
		return connections.values().stream().anyMatch(c -> c.user != null);
	}

	void sendTo(WebSocketSession session, LiveMessage message) {
		send(c -> c.session.getId().equals(session.getId()), message);
	}

	void sendToUser(long userId, LiveMessage message) {
		send(c -> isUser(c, userId), message);
	}

	/** To the people in {@code userIds} and to every administrator. */
	void sendToUsersAndAdmins(Set<Long> userIds, LiveMessage message) {
		send(c -> c.user != null && (c.user.isAdmin() || userIds.contains(c.user.id())), message);
	}

	void close(WebSocketSession session, CloseStatus status) {
		connections.remove(session.getId());
		try {
			session.close(status);
		}
		catch (IOException | RuntimeException e) {
			log.debug("Closing live connection {} failed: {}", session.getId(), e.toString());
		}
	}

	private long countOf(long userId) {
		return connections.values().stream().filter(c -> isUser(c, userId)).count();
	}

	private static boolean isUser(Connection connection, long userId) {
		CurrentUser user = connection.user;
		return user != null && user.id() == userId;
	}

	private void send(Predicate<Connection> to, LiveMessage message) {
		if (worker.isShutdown()) {
			return;
		}
		if (worker.getQueue().size() >= QUEUE_LIMIT) {
			log.warn("Dropped a live message of type {}: too many are waiting", message.type());
			return;
		}
		worker.execute(() -> deliver(to, message));
	}

	private void deliver(Predicate<Connection> to, LiveMessage message) {
		Set<Connection> receivers = connections.values().stream().filter(to).collect(Collectors.toSet());
		if (receivers.isEmpty()) {
			return;
		}
		TextMessage text = new TextMessage(json.writeValueAsString(message));
		for (Connection connection : receivers) {
			try {
				connection.session.sendMessage(text);
			}
			catch (IOException | RuntimeException e) {
				log.debug("Live connection {} is broken: {}", connection.session.getId(), e.toString());
				close(connection.session, CloseStatus.SESSION_NOT_RELIABLE);
			}
		}
	}

	private void closeExpired() {
		Instant now = Instant.now(clock);
		Set<String> ended = revokedSessions.among(connections.values().stream().map(c -> c.userSession).filter(Objects::nonNull)
				.collect(Collectors.toSet()));
		connections.values().stream()
				.filter(c -> !c.validUntil.isAfter(now) || (c.userSession != null && ended.contains(c.userSession))).toList()
				.forEach(c -> close(c.session, SIGN_IN_REQUIRED));
	}

	private void repeat(Runnable task, long millis) {
		worker.scheduleWithFixedDelay(() -> {
			try {
				task.run();
			}
			catch (RuntimeException e) {
				log.warn("Looking after the live connections failed; the next run tries again", e); // otherwise it would be the last
			}
		}, millis, millis, TimeUnit.MILLISECONDS);
	}

	/** The web apps connect again, to the new process after a deployment. */
	@Override
	public void destroy() {
		worker.shutdownNow();
		connections.values().forEach(c -> close(c.session, CloseStatus.GOING_AWAY));
	}
}
