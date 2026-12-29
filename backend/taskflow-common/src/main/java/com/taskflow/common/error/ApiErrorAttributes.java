package com.taskflow.common.error;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.boot.web.error.ErrorAttributeOptions;
import org.springframework.boot.webmvc.error.DefaultErrorAttributes;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.WebRequest;

import com.taskflow.common.web.CorrelationIdFilter;

/**
 * Shapes errors that never reach a controller (e.g. thrown by servlet filters and rendered
 * by Spring Boot's {@code /error} endpoint) like {@link ApiErrorResponse}, so clients see one format.
 */
@Component
public class ApiErrorAttributes extends DefaultErrorAttributes {

	private final Clock clock;

	public ApiErrorAttributes(Clock clock) {
		this.clock = clock;
	}

	@Override
	public Map<String, Object> getErrorAttributes(WebRequest webRequest, ErrorAttributeOptions options) {
		Map<String, Object> defaults = super.getErrorAttributes(webRequest, ErrorAttributeOptions.defaults());
		int status = defaults.get("status") instanceof Integer s ? s : 500;
		HttpStatus resolved = HttpStatus.resolve(status);

		Map<String, Object> body = new LinkedHashMap<>();
		body.put("timestamp", Instant.now(clock));
		body.put("status", status);
		body.put("error", resolved != null ? resolved.name() : "ERROR");
		body.put("message", status >= 500 ? "An unexpected error occurred. Please try again later."
				: resolved != null ? resolved.getReasonPhrase() : "Request failed.");
		body.put("path", defaults.getOrDefault("path", ""));
		Object requestId = webRequest.getAttribute(CorrelationIdFilter.MDC_KEY, RequestAttributes.SCOPE_REQUEST);
		if (requestId != null) {
			body.put("requestId", requestId);
		}
		return body;
	}
}
