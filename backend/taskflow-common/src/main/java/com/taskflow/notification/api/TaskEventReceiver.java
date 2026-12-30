package com.taskflow.notification.api;

import com.taskflow.task.api.TaskNotificationEvent;

/** Takes task events and turns them into notifications. Provided by the notification service. */
public interface TaskEventReceiver {

	/** Creates the notifications for one event. Not idempotent: receiving an event twice notifies twice. */
	void receive(TaskNotificationEvent event);
}
