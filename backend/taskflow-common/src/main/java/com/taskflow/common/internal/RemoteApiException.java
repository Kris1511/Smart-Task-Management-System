package com.taskflow.common.internal;

import org.springframework.http.HttpStatus;

import com.taskflow.common.error.ApiException;

/**
 * An expected error another TaskFlow service answered (404, 403, 409, 400 …), passed on to our client unchanged:
 * same status, code, message and field errors. Those messages were written to be shown to users.
 */
public class RemoteApiException extends ApiException {

	public RemoteApiException(HttpStatus status, String code, String message) {
		super(status, code, message);
	}
}
