package com.taskflow.common.error;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;

/**
 * Base class for expected business errors. The message is returned to the client,
 * so it must be safe to show (no internal identifiers, SQL or stack details).
 * Optional response headers (e.g. Retry-After, Set-Cookie) are applied by the global handler.
 */
public abstract class ApiException extends RuntimeException {

	private final HttpStatus status;
	private final String code;
	private final HttpHeaders headers = new HttpHeaders();

	protected ApiException(HttpStatus status, String code, String message) {
		super(message);
		this.status = status;
		this.code = code;
	}

	/** Adds a header to the error response; returns this for chaining. */
	public ApiException withHeader(String name, String value) {
		headers.add(name, value);
		return this;
	}

	public HttpStatus getStatus() {
		return status;
	}

	public String getCode() {
		return code;
	}

	public HttpHeaders getHeaders() {
		return HttpHeaders.readOnlyHttpHeaders(headers);
	}
}
