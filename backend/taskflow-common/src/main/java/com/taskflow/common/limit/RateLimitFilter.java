package com.taskflow.common.limit;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.PathContainer;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

import com.taskflow.common.error.ErrorResponseWriter;

/** Answers 429 with {@code Retry-After} when somebody uses the API more often than a rule allows. */
public class RateLimitFilter extends OncePerRequestFilter {

	private final List<Rule> rules;
	private final Function<HttpServletRequest, String> caller;
	private final RateLimiter limiter;
	private final ErrorResponseWriter errors;

	private record Rule(String name, Set<String> methods, List<PathPattern> paths, int limit, Duration period) {

		boolean matches(String method, PathContainer path) {
			return (methods.isEmpty() || methods.contains(method)) && paths.stream().anyMatch(p -> p.matches(path));
		}
	}

	/** @param caller whom a request counts for, e.g. "ip:203.0.113.7"; null = it is not limited */
	public RateLimitFilter(RateLimitProperties properties, Function<HttpServletRequest, String> caller, RateLimiter limiter,
			ErrorResponseWriter errors) {
		PathPatternParser parser = new PathPatternParser();
		this.rules = !properties.enabled() ? List.of() : properties.rules().entrySet().stream()
				.filter(e -> e.getValue().limit() > 0)
				.map(e -> new Rule(e.getKey(), Set.copyOf(e.getValue().methods()),
						e.getValue().paths().stream().map(parser::parse).toList(), e.getValue().limit(), e.getValue().period()))
				.toList();
		this.caller = caller;
		this.limiter = limiter;
		this.errors = errors;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		PathContainer path = PathContainer.parsePath(request.getRequestURI());
		List<Rule> matching = rules.stream().filter(rule -> rule.matches(request.getMethod(), path)).toList();
		String who = matching.isEmpty() ? null : caller.apply(request);
		if (who != null) {
			for (Rule rule : matching) {
				long wait = limiter.use(rule.name() + ":" + who, rule.limit(), rule.period());
				if (wait > 0) {
					response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(wait));
					errors.write(request, response, HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_REQUESTS",
							"Too many requests. Please try again in " + (wait == 1 ? "a second." : wait + " seconds."));
					return;
				}
			}
		}
		chain.doFilter(request, response);
	}
}
