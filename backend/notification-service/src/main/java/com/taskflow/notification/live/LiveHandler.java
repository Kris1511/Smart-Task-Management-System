package com.taskflow.notification.live;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import com.taskflow.common.security.CurrentUser;
import com.taskflow.common.security.CurrentUserArgumentResolver;
import com.taskflow.common.security.JwtClaims;
import com.taskflow.notification.repository.NotificationRepository;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * What the web app may send: {@code {"type":"sign-in","token":"<access token>"}}, first and again whenever it has a new
 * token. A browser cannot send an Authorization header with a WebSocket, and in the address the token would end up in
 * log files. Anything else closes the connection.
 */
@Component
public class LiveHandler extends TextWebSocketHandler {

	private static final Logger log = LoggerFactory.getLogger(LiveHandler.class);
	private static final int MAX_MESSAGE_BYTES = 4096;

	private final LiveConnections connections;
	private final NotificationRepository notifications;
	private final JwtDecoder tokens;
	private final JsonMapper json;

	record ClientMessage(String type, String token) {
	}

	public LiveHandler(LiveConnections connections, NotificationRepository notifications, JwtDecoder tokens, JsonMapper json) {
		this.connections = connections;
		this.notifications = notifications;
		this.tokens = tokens;
		this.json = json;
	}

	@Override
	public void afterConnectionEstablished(WebSocketSession session) {
		session.setTextMessageSizeLimit(MAX_MESSAGE_BYTES);
		if (!connections.open(session)) {
			connections.close(session, CloseStatus.SERVICE_OVERLOAD);
		}
	}

	@Override
	protected void handleTextMessage(WebSocketSession session, TextMessage message) {
		ClientMessage content = parse(message);
		if (content == null || !"sign-in".equals(content.type()) || content.token() == null) {
			connections.close(session, CloseStatus.POLICY_VIOLATION);
			return;
		}
		Jwt token;
		try {
			token = tokens.decode(content.token());
		}
		catch (JwtException e) {
			connections.close(session, LiveConnections.SIGN_IN_REQUIRED);
			return;
		}
		CurrentUser user = CurrentUserArgumentResolver.from(token);
		CloseStatus refused = connections.signIn(session, user, token.getClaimAsString(JwtClaims.SESSION), token.getExpiresAt());
		if (refused != null) {
			connections.close(session, refused);
			return;
		}
		connections.sendTo(session, LiveMessage.ready(notifications.countByRecipientUserIdAndReadFalse(user.id())));
	}

	private ClientMessage parse(TextMessage message) {
		try {
			return json.readValue(message.getPayload(), ClientMessage.class);
		}
		catch (JacksonException e) {
			return null;
		}
	}

	@Override
	public void handleTransportError(WebSocketSession session, Throwable exception) {
		log.debug("Live connection {} broke: {}", session.getId(), exception.toString()); // a closed laptop is not an error
	}

	@Override
	public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
		connections.closed(session);
	}
}
