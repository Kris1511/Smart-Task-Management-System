package com.taskflow.task.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.LongStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.slf4j.MDC;

import com.taskflow.common.error.Exceptions.ServiceUnavailableException;
import com.taskflow.notification.api.TaskEventReceiver;
import com.taskflow.task.api.TaskNotificationEvent;
import com.taskflow.task.api.TaskNotificationEvent.Kind;

@Timeout(30)
class TaskEventSenderTest {

	private final CountDownLatch release = new CountDownLatch(1);
	private final List<Long> sent = new CopyOnWriteArrayList<>();
	private TaskEventSender sender;

	private void start(TaskEventReceiver receiver) {
		sender = new TaskEventSender(receiver);
	}

	@AfterEach
	void stop() {
		release.countDown();
		MDC.clear();
		sender.destroy();
	}

	/** A notification service that does not answer until {@link #release}. */
	private void slowly(TaskNotificationEvent event) {
		try {
			release.await(20, TimeUnit.SECONDS);
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
		sent.add(event.taskId());
	}

	@Test
	void aSlowNotificationServiceDoesNotHoldUpTheCallerAndOrderIsKept() {
		start(this::slowly);
		LongStream.rangeClosed(1, 50).forEach(id -> sender.on(event(id)));
		assertThat(sent).isEmpty(); // the caller is already here while the first call still waits

		release.countDown();
		await().atMost(Duration.ofSeconds(10)).until(() -> sent.size() == 50);
		assertThat(sent).containsExactlyElementsOf(LongStream.rangeClosed(1, 50).boxed().toList());
	}

	@Test
	void aFullQueueDropsEventsInsteadOfFailingTheTaskChange() throws Exception {
		CountDownLatch working = new CountDownLatch(1);
		start(event -> {
			working.countDown();
			slowly(event);
		});
		sender.on(event(0));
		assertThat(working.await(10, TimeUnit.SECONDS)).isTrue(); // the worker holds one, the queue is empty
		LongStream.rangeClosed(1, TaskEventSender.QUEUE_CAPACITY + 5).forEach(id -> sender.on(event(id)));

		release.countDown();
		await().atMost(Duration.ofSeconds(10)).until(() -> sent.size() == TaskEventSender.QUEUE_CAPACITY + 1);
		sender.destroy();
		assertThat(sent).hasSize(TaskEventSender.QUEUE_CAPACITY + 1).last().isEqualTo((long) TaskEventSender.QUEUE_CAPACITY);
	}

	@Test
	void aFailedDeliveryDoesNotStopLaterOnes() {
		start(event -> {
			if (event.taskId() == 1) {
				throw new ServiceUnavailableException();
			}
			if (event.taskId() == 2) {
				throw new IllegalStateException("unexpected");
			}
			sent.add(event.taskId());
		});
		LongStream.rangeClosed(1, 3).forEach(id -> sender.on(event(id)));
		await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(sent).containsExactly(3L));
	}

	@Test
	void theRequestIdTravelsWithItsOwnEventOnly() {
		List<String> requestIds = new CopyOnWriteArrayList<>();
		start(event -> requestIds.add(String.valueOf(MDC.get("requestId"))));
		MDC.put("requestId", "request-one");
		sender.on(event(1));
		MDC.clear();
		sender.on(event(2));
		await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(requestIds).containsExactly("request-one", "null"));
	}

	@Test
	void queuedEventsAreStillSentOnShutdown() {
		start(event -> sent.add(event.taskId()));
		LongStream.rangeClosed(1, 20).forEach(id -> sender.on(event(id)));
		sender.destroy();
		assertThat(sent).hasSize(20);
		sender.on(event(21)); // after shutdown: dropped, but never an exception
		assertThat(sent).hasSize(20);
	}

	private static TaskNotificationEvent event(long taskId) {
		return new TaskNotificationEvent(Kind.ASSIGNED, taskId, "Task", 1, 2L, null, 1, null, null, List.of());
	}
}
