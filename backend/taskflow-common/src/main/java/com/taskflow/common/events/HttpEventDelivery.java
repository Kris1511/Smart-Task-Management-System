package com.taskflow.common.events;

import java.nio.charset.StandardCharsets;

import org.springframework.http.MediaType;

import com.taskflow.common.internal.ServiceClient;

/** {@link EventDelivery} over HTTP: posts to the notification service's internal endpoints. */
public class HttpEventDelivery implements EventDelivery {

	public static final String EVENT_ID_HEADER = "X-Event-Id";

	private final ServiceClient notifications;

	public HttpEventDelivery(ServiceClient notifications) {
		this.notifications = notifications;
	}

	@Override
	public void deliver(String eventId, EventKind kind, String json) {
		// Repeating is safe because of the event ID.
		notifications.read(rest -> rest.post().uri(kind.path()).header(EVENT_ID_HEADER, eventId)
				.contentType(MediaType.APPLICATION_JSON).body(json.getBytes(StandardCharsets.UTF_8)).retrieve().toBodilessEntity());
	}
}
