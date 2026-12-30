package com.taskflow.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.context.annotation.Primary;

import com.taskflow.common.error.Exceptions.ServiceUnavailableException;
import com.taskflow.notification.api.TaskEventReceiver;
import com.taskflow.task.api.TaskNotificationEvent;

/**
 * Stands in for the notification service and records what it was sent. The real client is tested against the real
 * endpoint in the notification service. Events arrive in the background, so tests wait for them.
 */
@Primary
public class RecordingTaskEventReceiver implements TaskEventReceiver {

	private final List<TaskNotificationEvent> received = new CopyOnWriteArrayList<>();
	private final AtomicInteger refused = new AtomicInteger();
	private volatile boolean reachable = true;

	@Override
	public void receive(TaskNotificationEvent event) {
		if (!reachable) {
			refused.incrementAndGet();
			throw new ServiceUnavailableException();
		}
		received.add(event);
	}

	/** {@code false} = behave as if the notification service were down. Reset it in a {@code finally}. */
	public void setReachable(boolean reachable) {
		refused.set(0);
		this.reachable = reachable;
	}

	/** Waits until {@code count} events have been refused since the service went "down". */
	public void awaitRefusals(int count) {
		await().atMost(Duration.ofSeconds(10)).pollInterval(Duration.ofMillis(10)).until(() -> refused.get() >= count);
	}

	/** Waits until exactly {@code count} events of the task have arrived and returns them in order of arrival. */
	public List<TaskNotificationEvent> awaitEvents(long taskId, int count) {
		await().atMost(Duration.ofSeconds(10)).pollInterval(Duration.ofMillis(10))
				.untilAsserted(() -> assertThat(eventsOf(taskId)).hasSize(count));
		return eventsOf(taskId);
	}

	public List<TaskNotificationEvent> eventsOf(long taskId) {
		return received.stream().filter(e -> e.taskId() == taskId).toList();
	}
}
