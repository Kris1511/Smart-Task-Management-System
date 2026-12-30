package com.taskflow.notification.api;

import org.springframework.http.MediaType;

import com.taskflow.common.internal.ServiceClient;
import com.taskflow.task.api.TaskNotificationEvent;

/** {@link TaskEventReceiver} over HTTP: posts to the notification service's {@value #TASK_EVENTS_PATH} endpoint. */
public class HttpTaskEventReceiver implements TaskEventReceiver {

	public static final String TASK_EVENTS_PATH = "/internal/notifications/task-events";

	private final ServiceClient notifications;

	public HttpTaskEventReceiver(ServiceClient notifications) {
		this.notifications = notifications;
	}

	@Override
	public void receive(TaskNotificationEvent event) {
		// A write: repeated only if the first attempt never arrived, so nobody is notified twice.
		notifications.write(rest -> rest.post().uri(TASK_EVENTS_PATH)
				.contentType(MediaType.APPLICATION_JSON).body(event).retrieve().toBodilessEntity());
	}
}
