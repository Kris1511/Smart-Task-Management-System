package com.taskflow.notification.api;

import com.taskflow.common.internal.ServiceClient;

/** {@link ProjectEventReceiver} over HTTP: posts to the notification service's {@value #PROJECT_CHANGES_PATH} endpoint. */
public class HttpProjectEventReceiver implements ProjectEventReceiver {

	public static final String PROJECT_CHANGES_PATH = "/internal/notifications/project-changes/{projectId}";

	private final ServiceClient notifications;

	public HttpProjectEventReceiver(ServiceClient notifications) {
		this.notifications = notifications;
	}

	@Override
	public void projectChanged(long projectId) {
		notifications.write(rest -> rest.post().uri(PROJECT_CHANGES_PATH, projectId).retrieve().toBodilessEntity());
	}
}
