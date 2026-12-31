package com.taskflow.common.events;

import com.taskflow.common.audit.AuditEvent;
import com.taskflow.project.api.ProjectMembershipEvent;
import com.taskflow.task.api.TaskNotificationEvent;

/** What the services tell the notification service, and where it takes it. */
public enum EventKind {

	TASK(TaskNotificationEvent.class, Paths.TASK),
	MEMBERSHIP(ProjectMembershipEvent.class, Paths.MEMBERSHIP),
	AUDIT(AuditEvent.class, Paths.AUDIT);

	/** Internal endpoints of the notification service. */
	public static final class Paths {

		public static final String TASK = "/internal/notifications/task-events";
		public static final String MEMBERSHIP = "/internal/notifications/membership-events";
		public static final String AUDIT = "/internal/audit/events";

		private Paths() {
		}
	}

	private final Class<?> payloadType;
	private final String path;

	EventKind(Class<?> payloadType, String path) {
		this.payloadType = payloadType;
		this.path = path;
	}

	/** What the event looks like as JSON. */
	public Class<?> payloadType() {
		return payloadType;
	}

	public String path() {
		return path;
	}
}
