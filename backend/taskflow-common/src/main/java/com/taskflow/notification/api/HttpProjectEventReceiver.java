package com.taskflow.notification.api;

import org.springframework.http.MediaType;

import com.taskflow.common.internal.ServiceClient;
import com.taskflow.project.api.ProjectMembershipEvent;

/** {@link ProjectEventReceiver} over HTTP: posts to the notification service's internal endpoints. */
public class HttpProjectEventReceiver implements ProjectEventReceiver {

	public static final String MEMBERSHIP_EVENTS_PATH = "/internal/notifications/membership-events";
	public static final String PROJECT_CHANGES_PATH = "/internal/notifications/project-changes/{projectId}";

	private final ServiceClient notifications;

	public HttpProjectEventReceiver(ServiceClient notifications) {
		this.notifications = notifications;
	}

	@Override
	public void membershipChanged(ProjectMembershipEvent event) {
		// A write: repeated only if the first attempt never arrived, so nobody is notified twice.
		notifications.write(rest -> rest.post().uri(MEMBERSHIP_EVENTS_PATH)
				.contentType(MediaType.APPLICATION_JSON).body(event).retrieve().toBodilessEntity());
	}

	@Override
	public void projectChanged(long projectId) {
		notifications.write(rest -> rest.post().uri(PROJECT_CHANGES_PATH, projectId).retrieve().toBodilessEntity());
	}
}
