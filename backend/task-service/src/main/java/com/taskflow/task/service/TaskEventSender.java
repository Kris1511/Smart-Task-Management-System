package com.taskflow.task.service;

import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.taskflow.common.error.Exceptions.ServiceUnavailableException;
import com.taskflow.notification.api.TaskEventReceiver;
import com.taskflow.task.api.TaskNotificationEvent;

/**
 * Sends task events to the notification service once the task change has committed, so a rolled-back change never
 * notifies anyone. Best effort: a slow or unreachable notification service neither delays nor fails the task change,
 * it only costs the notification (logged).
 *
 * <p>One background thread keeps the events in order; the queue is bounded so an outage cannot use up memory. On
 * shutdown, queued events get {@value #SHUTDOWN_SECONDS} seconds to go out.
 */
@Component
public class TaskEventSender implements DisposableBean {

	private static final Logger log = LoggerFactory.getLogger(TaskEventSender.class);

	static final int QUEUE_CAPACITY = 500;
	static final int SHUTDOWN_SECONDS = 10;

	private final TaskEventReceiver receiver;
	private final ThreadPoolTaskExecutor worker = new ThreadPoolTaskExecutor();

	public TaskEventSender(TaskEventReceiver receiver) {
		this.receiver = receiver;
		worker.setCorePoolSize(1);
		worker.setMaxPoolSize(1);
		worker.setQueueCapacity(QUEUE_CAPACITY);
		worker.setThreadNamePrefix("task-events-");
		worker.setWaitForTasksToCompleteOnShutdown(true);
		worker.setAwaitTerminationSeconds(SHUTDOWN_SECONDS);
		worker.initialize();
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void on(TaskNotificationEvent event) {
		Map<String, String> logContext = MDC.getCopyOfContextMap(); // the request ID travels with the event
		try {
			worker.execute(() -> send(event, logContext));
		}
		catch (TaskRejectedException e) {
			log.warn("Dropped the {} event of task {}: the queue to the notification service is full or closed",
					event.kind(), event.taskId());
		}
	}

	private void send(TaskNotificationEvent event, Map<String, String> logContext) {
		if (logContext != null) {
			MDC.setContextMap(logContext);
		}
		try {
			receiver.receive(event);
		}
		catch (ServiceUnavailableException e) {
			log.warn("Nobody was notified of the {} event of task {}: the notification service is unavailable",
					event.kind(), event.taskId());
		}
		catch (RuntimeException e) {
			log.warn("Nobody was notified of the {} event of task {}", event.kind(), event.taskId(), e);
		}
		finally {
			MDC.clear();
		}
	}

	@Override
	public void destroy() {
		worker.shutdown();
	}
}
