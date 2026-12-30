package com.taskflow.gateway;

import java.io.IOException;
import java.util.regex.Pattern;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import com.taskflow.common.error.ErrorResponseWriter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Lets only plain paths through. An encoded or relative path ({@code /api/projects/%2e%2e/%2e%2e/internal/...}) could
 * match a route here and mean something else to the service behind it. No TaskFlow path needs such characters; user
 * input belongs in the query string or the body.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class RequestPathFilter extends OncePerRequestFilter {

	/** Segments of letters, digits and {@code - _ ~ .}, none empty or starting with a dot; a trailing slash is allowed. */
	private static final Pattern PLAIN = Pattern.compile("/|(/[A-Za-z0-9_~-][A-Za-z0-9._~-]*)+/?");

	private final ErrorResponseWriter errors;

	public RequestPathFilter(ErrorResponseWriter errors) {
		this.errors = errors;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		if (PLAIN.matcher(request.getRequestURI()).matches()) {
			chain.doFilter(request, response);
		}
		else {
			errors.write(request, response, HttpStatus.BAD_REQUEST, "BAD_REQUEST", "The request path is not valid.");
		}
	}
}
