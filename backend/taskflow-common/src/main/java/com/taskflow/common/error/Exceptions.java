package com.taskflow.common.error;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;

/** Standard business exceptions, one per HTTP outcome. */
public final class Exceptions {

	private Exceptions() {
	}

	/** 404 — also used instead of 403 where revealing that a resource exists would leak data. */
	public static class NotFoundException extends ApiException {
		public NotFoundException(String message) {
			super(HttpStatus.NOT_FOUND, "NOT_FOUND", message);
		}
	}

	/** 409 — the request conflicts with current state (duplicate email, duplicate member, …). */
	public static class ConflictException extends ApiException {
		public ConflictException(String message) {
			super(HttpStatus.CONFLICT, "CONFLICT", message);
		}
	}

	/** 400 — a business rule rejected otherwise well-formed input. */
	public static class BadRequestException extends ApiException {
		public BadRequestException(String message) {
			super(HttpStatus.BAD_REQUEST, "BAD_REQUEST", message);
		}
	}

	/** 401 — credentials or session are invalid. Keep messages generic (no account enumeration). */
	public static class UnauthorizedException extends ApiException {
		public UnauthorizedException(String message) {
			super(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", message);
		}
	}

	/** 429 — rate limit reached; {@code Retry-After} tells the client when to try again. */
	public static class TooManyRequestsException extends ApiException {
		private final long retryAfterSeconds;

		public TooManyRequestsException(String message, long retryAfterSeconds) {
			super(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_REQUESTS", message);
			this.retryAfterSeconds = Math.max(1, retryAfterSeconds);
			withHeader(HttpHeaders.RETRY_AFTER, Long.toString(this.retryAfterSeconds));
		}

		public long getRetryAfterSeconds() {
			return retryAfterSeconds;
		}
	}

	/** 403 — authenticated, but not allowed to perform this action. */
	public static class ForbiddenException extends ApiException {
		public ForbiddenException(String message) {
			super(HttpStatus.FORBIDDEN, "FORBIDDEN", message);
		}
	}

	/** 507 — the disk for uploaded files is nearly full. */
	public static class InsufficientStorageException extends ApiException {
		public InsufficientStorageException() {
			super(HttpStatus.INSUFFICIENT_STORAGE, "INSUFFICIENT_STORAGE",
					"There is no space for more files at the moment. Please tell an administrator.");
		}
	}

	/**
	 * 503 — another TaskFlow service this request needs did not answer (down, timed out or failing).
	 * Nothing was changed by the failed call's caller; the client may retry later.
	 */
	public static class ServiceUnavailableException extends ApiException {
		public static final String MESSAGE = "A required service is temporarily unavailable. Please try again shortly.";

		public ServiceUnavailableException() {
			super(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE", MESSAGE);
		}
	}
}
