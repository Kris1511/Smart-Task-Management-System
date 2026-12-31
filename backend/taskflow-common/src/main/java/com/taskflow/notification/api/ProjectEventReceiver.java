package com.taskflow.notification.api;

/** Takes signals about projects. Provided by the notification service. */
public interface ProjectEventReceiver {

	/**
	 * Something in the project changed: the people who may see it and have the web app open get a signal to load it again. A
	 * signal may get lost; what must arrive goes through {@link com.taskflow.common.events.OutgoingEvents}.
	 */
	void projectChanged(long projectId);
}
