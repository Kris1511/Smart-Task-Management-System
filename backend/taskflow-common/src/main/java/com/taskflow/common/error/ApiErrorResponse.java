package com.taskflow.common.error;

import java.time.Instant;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * The single error shape returned by every endpoint (SRS §8, docs/API_CONTRACTS.md).
 *
 * @param error      stable machine-readable code, e.g. {@code NOT_FOUND}, {@code VALIDATION_FAILED}
 * @param message    safe, human-readable text; never contains stack traces, SQL or secrets
 * @param requestId  correlation ID, also sent in the {@code X-Request-Id} response header
 * @param fieldErrors present only for validation failures
 */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record ApiErrorResponse(
		Instant timestamp,
		int status,
		String error,
		String message,
		String path,
		String requestId,
		List<FieldErrorDetail> fieldErrors) {

	public record FieldErrorDetail(String field, String message) {
	}
}
