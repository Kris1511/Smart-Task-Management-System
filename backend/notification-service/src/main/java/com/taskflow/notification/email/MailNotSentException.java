package com.taskflow.notification.email;

/** The message says why, without the address and without the server's own text, which may contain it. */
class MailNotSentException extends Exception {

	private static final long serialVersionUID = 1L;

	enum Reason {
		/** The server cannot be reached or does not let us in. Holds for every other email as well. */
		SERVER_UNAVAILABLE,
		/** The server asks to try again later. */
		TRY_LATER,
		/** The server refused it for good, or stopped answering when it might already have taken it. */
		FINAL
	}

	private final Reason reason;

	MailNotSentException(Reason reason, String message, Throwable cause) {
		super(message, cause);
		this.reason = reason;
	}

	Reason reason() {
		return reason;
	}
}
