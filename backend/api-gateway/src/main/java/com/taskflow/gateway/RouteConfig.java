package com.taskflow.gateway;

import static org.springframework.cloud.gateway.server.mvc.filter.BeforeFilterFunctions.setPath;
import static org.springframework.cloud.gateway.server.mvc.filter.BeforeFilterFunctions.uri;
import static org.springframework.cloud.gateway.server.mvc.handler.GatewayRouterFunctions.route;
import static org.springframework.cloud.gateway.server.mvc.handler.HandlerFunctions.http;
import static org.springframework.cloud.gateway.server.mvc.handler.HandlerFunctions.websocket;
import static org.springframework.cloud.gateway.server.mvc.predicate.GatewayRequestPredicates.path;

import java.net.URI;
import java.net.http.HttpClient;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.servlet.function.RequestPredicate;
import org.springframework.web.servlet.function.RequestPredicates;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.RouterFunctions;
import org.springframework.web.servlet.function.ServerRequest;
import org.springframework.web.servlet.function.ServerResponse;

import com.taskflow.common.docs.ApiDocsConfig;

/**
 * Which service answers which path. Default deny: a path that is not listed here is a 404, so {@code /internal/**} and
 * the services' actuator endpoints cannot be reached from outside. A new API prefix must be added here.
 */
@Configuration(proxyBeanMethods = false)
public class RouteConfig {

	static final String LIVE_NOTIFICATIONS = "/api/notifications/live";
	static final String DOCS = "/api/docs";

	@Bean
	RouterFunction<ServerResponse> routes(GatewayProperties properties, GatewayErrors errors,
			@Value("${springdoc.api-docs.enabled}") boolean docs) {
		GatewayProperties.Services services = properties.services();
		return service("auth", services.auth(), errors, "/api/auth/**", "/api/users/**", "/api/directory/**")
				.and(service("project", services.project(), errors, "/api/projects/**"))
				.and(service("task", services.task(), errors, "/api/tasks/**", "/api/dashboard/**", "/api/team/**",
						"/api/analytics/**", "/api/reports/**"))
				.and(liveNotifications(services.notification()))
				.and(service("notification", services.notification(), errors, "/api/notifications/**", "/api/audit/**",
						"/api/system/**"))
				.and(docs ? docs(services, errors) : RouterFunctions.route(RequestPredicates.all(), errors::notFound));
	}

	/** The page {@value #DOCS} and the services' descriptions, which it loads. The page's own files are springdoc's. */
	private static RouterFunction<ServerResponse> docs(GatewayProperties.Services services, GatewayErrors errors) {
		RequestPredicate pageFiles = RequestPredicates.GET(DOCS + "/spec/**").or(RequestPredicates.GET(DOCS + "/ui"))
				.or(RequestPredicates.GET(DOCS + "/swagger-ui/**"));
		return RouterFunctions.route(RequestPredicates.GET(DOCS), request -> ServerResponse.temporaryRedirect(URI.create(DOCS + "/ui")).build())
				.and(description("auth", services.auth(), errors))
				.and(description("project", services.project(), errors))
				.and(description("task", services.task(), errors))
				.and(description("notification", services.notification(), errors))
				.and(RouterFunctions.route(pageFiles.negate(), errors::notFound));
	}

	private static RouterFunction<ServerResponse> description(String name, URI url, GatewayErrors errors) {
		return route(name + "-docs").GET(DOCS + "/" + name, http()).before(uri(url)).before(setPath(ApiDocsConfig.PATH))
				.filter(errors.unreachable(name)).build();
	}

	/** The only WebSocket. The notification service checks who it is; the allowed web pages are in application.yml. */
	private static RouterFunction<ServerResponse> liveNotifications(URI url) {
		return route("live").route(path(LIVE_NOTIFICATIONS).and(RequestPredicates.headers(RouteConfig::wantsWebSocket)), websocket())
				.before(uri(url)).build();
	}

	private static boolean wantsWebSocket(ServerRequest.Headers headers) {
		return headers.header(HttpHeaders.UPGRADE).stream().anyMatch("websocket"::equalsIgnoreCase);
	}

	private static RouterFunction<ServerResponse> service(String name, URI url, GatewayErrors errors, String... paths) {
		return route(name).route(path(paths), http()).before(uri(url)).filter(errors.unreachable(name)).build();
	}

	/** Requests are sent once: the gateway cannot know whether repeating one is safe. Redirects are passed on, not followed. */
	@Bean
	ClientHttpRequestFactory serviceRequestFactory(GatewayProperties properties) {
		HttpClient http = HttpClient.newBuilder()
				.version(HttpClient.Version.HTTP_1_1)
				.connectTimeout(properties.connectTimeout())
				.followRedirects(HttpClient.Redirect.NEVER)
				.build();
		JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(http);
		factory.setReadTimeout(properties.readTimeout());
		return factory;
	}
}
