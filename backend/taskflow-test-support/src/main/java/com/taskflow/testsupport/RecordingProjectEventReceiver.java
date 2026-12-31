package com.taskflow.testsupport;

import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.context.annotation.Primary;

import com.taskflow.notification.api.ProjectEventReceiver;

/**
 * Stands in for the notification service and records the signals that a project changed. The real client is
 * tested against the real endpoint in the notification service. Signals arrive in the background, so tests wait for them.
 */
@Primary
public class RecordingProjectEventReceiver implements ProjectEventReceiver {

	private final Map<Long, AtomicInteger> changes = new ConcurrentHashMap<>();

	@Override
	public void projectChanged(long projectId) {
		changes.computeIfAbsent(projectId, id -> new AtomicInteger()).incrementAndGet();
	}

	public int changesOf(long projectId) {
		AtomicInteger count = changes.get(projectId);
		return count == null ? 0 : count.get();
	}

	/** Waits until more change signals of the project have arrived than {@code before}. */
	public void awaitChange(long projectId, int before) {
		await().atMost(Duration.ofSeconds(10)).pollInterval(Duration.ofMillis(10)).until(() -> changesOf(projectId) > before);
	}
}
