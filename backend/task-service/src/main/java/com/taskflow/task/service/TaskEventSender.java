package com.taskflow.task.service;

import org.springframework.beans.factory.DisposableBean;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.taskflow.common.internal.BackgroundSender;
import com.taskflow.notification.api.TaskEventReceiver;
import com.taskflow.task.api.TaskNotificationEvent;

/**
 * Sends task events to the notification service once the task change has committed, so a rolled-back change never
 * notifies anyone. Best effort: a slow or unreachable notification service neither delays nor fails the task change,
 * it only costs the notification (logged). See {@link BackgroundSender}.
 */
@Component
public class TaskEventSender implements DisposableBean {

	static final int QUEUE_CAPACITY = BackgroundSender.QUEUE_CAPACITY;

	private final TaskEventReceiver receiver;
	private final BackgroundSender background = new BackgroundSender("task-events");

	public TaskEventSender(TaskEventReceiver receiver) {
		this.receiver = receiver;
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void on(TaskNotificationEvent event) {
		background.send("the " + event.kind() + " event of task " + event.taskId(), () -> receiver.receive(event));
	}

	@Override
	public void destroy() {
		background.close();
	}
}
