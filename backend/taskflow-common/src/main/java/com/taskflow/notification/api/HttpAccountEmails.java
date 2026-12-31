package com.taskflow.notification.api;

import com.taskflow.common.internal.ServiceClient;

/** {@link AccountEmails} over HTTP. */
public class HttpAccountEmails implements AccountEmails {

	public static final String PATH = "/internal/emails/account";

	private final ServiceClient notifications;

	public HttpAccountEmails(ServiceClient notifications) {
		this.notifications = notifications;
	}

	@Override
	public void requireAvailable() {
		notifications.read(rest -> rest.get().uri(PATH).retrieve().toBodilessEntity());
	}

	@Override
	public void send(AccountEmail email) {
		notifications.write(rest -> rest.post().uri(PATH).body(email).retrieve().toBodilessEntity()); // not twice
	}
}
