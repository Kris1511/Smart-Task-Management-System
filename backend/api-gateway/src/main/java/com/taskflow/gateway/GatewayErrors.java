package com.taskflow.gateway;

import java.net.ConnectException;
import java.net.UnknownHostException;
import java.net.http.HttpConnectTimeoutException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.servlet.function.HandlerFilterFunction;
import org.springframework.web.servlet.function.ServerRequest;
import org.springframework.web.servlet.function.ServerResponse;

import com.taskflow.common.error.ApiErrorResponse;
import com.taskflow.common.error.Exceptions.ServiceUnavailableException;
import com.taskflow.common.web.CorrelationIdFilter;

/** The gateway's own errors, in the same format as the services'. Errors the services answer with pass through unchanged. */
@Component
public class GatewayErrors {

	static final String TIMEOUT_MESSAGE =
			"The server did not answer in time. If you were saving something, check whether it was saved before trying again.";

	private static final Logger log = LoggerFactory.getLogger(GatewayErrors.class);

	private final Clock clock;

	public GatewayErrors(Clock clock) {
		this.clock = clock;
	}

	ServerResponse notFound(ServerRequest request) {
		return error(request, HttpStatus.NOT_FOUND, "NOT_FOUND", "The requested resource was not found.");
	}

	/**
	 * 503 when the service never got the request, so nothing can have changed; 504 when it did but no answer came back,
	 * so the change may have been made.
	 */
	HandlerFilterFunction<ServerResponse, ServerResponse> unreachable(String service) {
		return (request, next) -> {
			try {
				return next.handle(request);
			}
			catch (ResourceAccessException ex) {
				Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
				log.warn("{} {} got no answer from the {} service: {}", request.method(), request.path(), service,
						cause.getClass().getSimpleName());
				return neverDelivered(ex)
						? error(request, HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE", ServiceUnavailableException.MESSAGE)
						: error(request, HttpStatus.GATEWAY_TIMEOUT, "GATEWAY_TIMEOUT", TIMEOUT_MESSAGE);
			}
		};
	}

	private ServerResponse error(ServerRequest request, HttpStatus status, String code, String message) {
		return ServerResponse.status(status).contentType(MediaType.APPLICATION_JSON)
				.body(new ApiErrorResponse(Instant.now(clock), status.value(), code, message, request.path(),
						CorrelationIdFilter.currentRequestId(request.servletRequest()), List.of()));
	}

	private static boolean neverDelivered(Throwable ex) {
		for (Throwable t = ex; t != null; t = t.getCause()) {
			if (t instanceof ConnectException || t instanceof HttpConnectTimeoutException || t instanceof UnknownHostException) {
				return true;
			}
		}
		return false;
	}
}
