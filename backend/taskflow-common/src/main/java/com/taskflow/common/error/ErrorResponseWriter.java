package com.taskflow.common.error;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;

import com.taskflow.common.web.CorrelationIdFilter;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import tools.jackson.databind.json.JsonMapper;

/** Writes {@link ApiErrorResponse} directly to the response, for errors raised in servlet filters. */
@Component
public class ErrorResponseWriter {

	private final JsonMapper jsonMapper;
	private final Clock clock;

	public ErrorResponseWriter(JsonMapper jsonMapper, Clock clock) {
		this.jsonMapper = jsonMapper;
		this.clock = clock;
	}

	public void write(HttpServletRequest request, HttpServletResponse response, HttpStatus status, String code, String message)
			throws IOException {
		ApiErrorResponse body = new ApiErrorResponse(Instant.now(clock), status.value(), code, message, request.getRequestURI(),
				CorrelationIdFilter.currentRequestId(request), List.of());
		response.setStatus(status.value());
		response.setContentType(MediaType.APPLICATION_JSON_VALUE);
		response.setCharacterEncoding("UTF-8");
		jsonMapper.writeValue(response.getOutputStream(), body);
	}
}
