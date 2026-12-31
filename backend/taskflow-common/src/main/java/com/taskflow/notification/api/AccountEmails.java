package com.taskflow.notification.api;

/** Sends emails about accounts. Provided by the notification service. */
public interface AccountEmails {

	/** The error code when no mail server is set up. */
	String NOT_SET_UP = "EMAIL_NOT_SET_UP";

	/** @throws com.taskflow.common.error.ApiException 409 {@value #NOT_SET_UP} if TaskFlow cannot send emails */
	void requireAvailable();

	/**
	 * Takes the email and sends it in the background; returns before the mail server has it.
	 *
	 * @throws com.taskflow.common.error.ApiException 409 {@value #NOT_SET_UP} if TaskFlow cannot send emails
	 */
	void send(AccountEmail email);
}
