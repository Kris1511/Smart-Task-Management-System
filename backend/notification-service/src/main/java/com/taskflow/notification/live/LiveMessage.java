package com.taskflow.notification.live;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.taskflow.notification.dto.NotificationDtos.NotificationResponse;

/** What the server sends over a live connection. Only the fields of the message's own type are set. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record LiveMessage(String type, Long unreadCount, NotificationResponse notification, Long projectId) {

	/** Signed in; from now on nothing is missed. */
	static LiveMessage ready(long unreadCount) {
		return new LiveMessage("ready", unreadCount, null, null);
	}

	static LiveMessage notification(NotificationResponse notification, long unreadCount) {
		return new LiveMessage("notification", unreadCount, notification, null);
	}

	/** Notifications were marked as read or unread, perhaps in another tab. */
	static LiveMessage unreadCount(long unreadCount) {
		return new LiveMessage("unread-count", unreadCount, null, null);
	}

	/** Something in a project the person may see has changed. Says what to load again, not what it is. */
	static LiveMessage projectChanged(long projectId) {
		return new LiveMessage("project-changed", null, null, projectId);
	}

	/** Keeps the connection open through proxies, and tells the web app that it still works. */
	static LiveMessage ping() {
		return new LiveMessage("ping", null, null, null);
	}
}
