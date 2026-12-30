package com.taskflow.notification.api;

import com.taskflow.project.api.ProjectMembershipEvent;

/** Takes events about projects. Provided by the notification service. */
public interface ProjectEventReceiver {

	/** Tells the person concerned. Not idempotent: receiving an event twice notifies twice. */
	void membershipChanged(ProjectMembershipEvent event);

	/** Something in the project changed: the people who may see it and have the web app open get a signal to load it again. */
	void projectChanged(long projectId);
}
