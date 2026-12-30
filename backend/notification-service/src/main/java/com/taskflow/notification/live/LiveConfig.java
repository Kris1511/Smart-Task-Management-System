package com.taskflow.notification.live;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

import com.taskflow.common.security.SecurityRules;

/** The WebSocket at {@value #PATH}. */
@Configuration(proxyBeanMethods = false)
@EnableWebSocket
@EnableConfigurationProperties(LiveProperties.class)
public class LiveConfig implements WebSocketConfigurer {

	public static final String PATH = "/api/notifications/live";

	private final LiveHandler handler;

	public LiveConfig(LiveHandler handler) {
		this.handler = handler;
	}

	/**
	 * The gateway checks which web pages may connect. It passes the page's origin on, which never is this service's own
	 * address. A foreign page would gain nothing anyway: it does not have the token, and there is no cookie.
	 */
	@Override
	public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
		registry.addHandler(handler, PATH).setAllowedOriginPatterns("*");
	}

	/** Opening the connection is open to all; it is useless until {@link LiveHandler} has seen a valid token. */
	@Bean
	SecurityRules liveConnectionRules() {
		return rules -> rules.requestMatchers(HttpMethod.GET, PATH).permitAll();
	}
}
