package com.taskflow.auth.service;

import org.springframework.http.HttpStatus;

import com.taskflow.common.error.ApiException;

/** Errors the web app reacts to in a special way, by their code. */
public final class AuthErrors {

	private AuthErrors() {
	}

	/** The code or its browser value is not valid any more: start again. */
	public static class CodeExpiredException extends ApiException {
		public CodeExpiredException(String message) {
			super(HttpStatus.BAD_REQUEST, "CODE_EXPIRED", message);
		}
	}

	public static class WrongCodeException extends ApiException {
		public static final String MESSAGE = "This code is not right. Please check it and try again.";

		public WrongCodeException() {
			super(HttpStatus.BAD_REQUEST, "WRONG_CODE", MESSAGE);
			withFieldError("code", MESSAGE);
		}
	}

	public static class InvalidResetLinkException extends ApiException {
		public InvalidResetLinkException() {
			super(HttpStatus.BAD_REQUEST, "INVALID_RESET_LINK",
					"This link is not valid any more. Links work once and for a short time only. Please ask for a new one.");
		}
	}
}
