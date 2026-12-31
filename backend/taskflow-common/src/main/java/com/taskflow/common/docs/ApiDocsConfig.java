package com.taskflow.common.docs;

import java.util.List;
import java.util.Map;

import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.customizers.ParameterCustomizer;
import org.springdoc.core.utils.SpringDocUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;

import com.taskflow.common.error.ApiErrorResponse;
import com.taskflow.common.security.CurrentUser;
import com.taskflow.common.security.SecurityRules;

import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;

/**
 * The machine-readable description (OpenAPI) of a service's public endpoints, made from the controllers. The gateway shows
 * those of all services on one page. Only there when {@code API_DOCS_ENABLED=true}.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnBooleanProperty("springdoc.api-docs.enabled")
public class ApiDocsConfig {

	/** What the gateway fetches. Not reachable from outside by this path. */
	public static final String PATH = "/v3/api-docs";

	private static final String TOKEN = "accessToken";
	private static final String ERROR = "ApiErrorResponse";

	static {
		SpringDocUtils.getConfig().addRequestWrapperToIgnore(CurrentUser.class); // comes from the token, nobody sends it
	}

	@Bean
	OpenAPI apiDescription(@Value("${spring.application.name}") String service) {
		String name = service.replace("-service", "");
		return new OpenAPI()
				.info(new Info().title("TaskFlow: " + name).version("1").description("""
						Sign in with `POST /api/auth/login` (in the part "auth"), copy the `accessToken` from the answer, press \
						**Authorize** and paste it. It is valid for 15 minutes.

						Points in time are UTC (`2027-01-31T09:30:00Z`), dates have no time zone (`2027-01-31`). Every answer has \
						a header `X-Request-Id`, which leads to the log files."""))
				.servers(List.of(new Server().url("/").description("This gateway")))
				.components(new Components().addSecuritySchemes(TOKEN, new SecurityScheme().type(SecurityScheme.Type.HTTP)
						.scheme("bearer").bearerFormat("JWT")))
				.addSecurityItem(new SecurityRequirement().addList(TOKEN));
	}

	/** Parameters that mean the same everywhere. */
	private static final Map<String, String> PARAMETERS = Map.of(
			"page", "The first page is 0",
			"size", "Entries per page, at most 100",
			"sort", "A field, and `asc` or `desc`: `createdAt,desc`",
			"tz", "Time zone, such as `Asia/Kolkata`; it decides when a day begins. Default: UTC",
			"q", "Part of a name or text");

	@Bean
	ParameterCustomizer commonParameters() {
		return (parameter, method) -> {
			if (parameter != null && parameter.getDescription() == null) {
				parameter.setDescription(PARAMETERS.get(parameter.getName()));
			}
			return parameter;
		};
	}

	/** Adds the errors every endpoint can answer with, so that they need not be written at each. */
	@Bean
	OpenApiCustomizer errorAnswers() {
		return api -> {
			ModelConverters.getInstance(true).readAll(ApiErrorResponse.class).forEach(api.getComponents()::addSchemas);
			if (api.getPaths() != null) {
				api.getPaths().forEach((path, item) -> item.readOperationsMap()
						.forEach((method, operation) -> addErrors(path, method, operation)));
			}
		};
	}

	private static void addErrors(String path, PathItem.HttpMethod method, Operation operation) {
		boolean isPublic = operation.getSecurity() != null && operation.getSecurity().isEmpty();
		boolean hasInput = operation.getRequestBody() != null || operation.getParameters() != null;
		boolean changes = method != PathItem.HttpMethod.GET;
		if (hasInput) {
			error(operation, 400, "The request is not valid; `fieldErrors` names the fields");
		}
		error(operation, 401, isPublic ? "Not signed in" : "The access token is missing, wrong or no longer valid");
		if (!isPublic) {
			error(operation, 403, "You may not do that");
		}
		if (path.contains("{")) {
			error(operation, 404, "It does not exist, or you may not see it");
		}
		if (changes && !isPublic) {
			error(operation, 409, "Not possible in the present state, or somebody else has changed it");
		}
		error(operation, 429, "Too many requests");
		operation.getResponses().get("429").addHeaderObject("Retry-After",
				new Header().description("Seconds until it is possible again").schema(new IntegerSchema()));
	}

	private static void error(Operation operation, int status, String description) {
		operation.getResponses().computeIfAbsent(Integer.toString(status), key -> new ApiResponse().description(description)
				.content(new Content().addMediaType("application/json",
						new MediaType().schema(new Schema<>().$ref(ERROR)).example(example(status)))));
	}

	private static Map<String, Object> example(int status) {
		String code = switch (status) {
			case 400 -> "VALIDATION_FAILED";
			case 401 -> "UNAUTHORIZED";
			case 403 -> "FORBIDDEN";
			case 404 -> "NOT_FOUND";
			case 409 -> "CONFLICT";
			default -> "TOO_MANY_REQUESTS";
		};
		return Map.of("status", status, "error", code, "message", "A sentence for people", "path", "/api/…",
				"requestId", "3f0c…", "timestamp", "2027-01-31T09:30:00Z");
	}

	/** Nothing in it is secret, and the gateway has no token. */
	@Bean
	SecurityRules apiDocsRules() {
		return rules -> rules.requestMatchers(HttpMethod.GET, PATH).permitAll();
	}
}
