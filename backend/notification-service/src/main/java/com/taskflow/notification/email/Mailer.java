package com.taskflow.notification.email;

/** Hands an email to a mail server. */
interface Mailer {

	/** @throws MailNotSentException if the server did not take it, or may not have */
	void send(String address, Email email) throws MailNotSentException;
}
