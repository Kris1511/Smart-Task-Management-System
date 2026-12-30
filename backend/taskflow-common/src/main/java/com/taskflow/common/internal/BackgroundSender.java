package com.taskflow.common.internal;

import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import com.taskflow.common.error.Exceptions.ServiceUnavailableException;

/**
 * Calls another service in the background, for messages that may get lost but must never delay or fail the change they
 * are about. One thread keeps them in order; the queue is bounded so an outage cannot use up memory. On shutdown,
 * queued messages get {@value #SHUTDOWN_SECONDS} seconds to go out.
 */
public class BackgroundSender implements AutoCloseable {

	private static final Logger log = LoggerFactory.getLogger(BackgroundSender.class);

	public static final int QUEUE_CAPACITY = 500;
	static final int SHUTDOWN_SECONDS = 10;

	private final ThreadPoolTaskExecutor worker = new ThreadPoolTaskExecutor();

	/** @param name what is sent, for the name of the thread */
	public BackgroundSender(String name) {
		worker.setCorePoolSize(1);
		worker.setMaxPoolSize(1);
		worker.setQueueCapacity(QUEUE_CAPACITY);
		worker.setThreadNamePrefix(name + "-");
		worker.setWaitForTasksToCompleteOnShutdown(true);
		worker.setAwaitTerminationSeconds(SHUTDOWN_SECONDS);
		worker.initialize();
	}

	/**
	 * Returns at once.
	 *
	 * @param description for the log if it cannot be sent, e.g. "the ASSIGNED event of task 5"
	 * @return false if it was dropped, because the queue is full or closed
	 */
	public boolean send(String description, Runnable call) {
		Map<String, String> logContext = MDC.getCopyOfContextMap(); // the request ID travels with the message
		try {
			worker.execute(() -> run(description, call, logContext));
			return true;
		}
		catch (TaskRejectedException e) {
			log.warn("Dropped {}: the queue is full or closed", description);
			return false;
		}
	}

	private static void run(String description, Runnable call, Map<String, String> logContext) {
		if (logContext != null) {
			MDC.setContextMap(logContext);
		}
		try {
			call.run();
		}
		catch (ServiceUnavailableException e) {
			log.warn("Could not send {}: the other service is unavailable", description);
		}
		catch (RuntimeException e) {
			log.warn("Could not send {}", description, e);
		}
		finally {
			MDC.clear();
		}
	}

	@Override
	public void close() {
		worker.shutdown();
	}
}
