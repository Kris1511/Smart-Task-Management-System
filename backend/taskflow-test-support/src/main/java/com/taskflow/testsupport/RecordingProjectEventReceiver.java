package com.taskflow.testsupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.context.annotation.Primary;

import com.taskflow.notification.api.ProjectEventReceiver;
import com.taskflow.project.api.ProjectMembershipEvent;

/**
 * Stands in for the notification service and records what it was told about projects. The real client is tested against
 * the real endpoint in the notification service. Events arrive in the background, so tests wait for them.
 */
@Primary
public class RecordingProjectEventReceiver implements ProjectEventReceiver {

	private final List<ProjectMembershipEvent> memberships = new CopyOnWriteArrayList<>();
	private final Map<Long, AtomicInteger> changes = new ConcurrentHashMap<>();

	@Override
	public void membershipChanged(ProjectMembershipEvent event) {
		memberships.add(event);
	}

	@Override
	public void projectChanged(long projectId) {
		changes.computeIfAbsent(projectId, id -> new AtomicInteger()).incrementAndGet();
	}

	/** Waits until exactly {@code count} membership events of the project have arrived, and returns them in order. */
	public List<ProjectMembershipEvent> awaitMembershipEvents(long projectId, int count) {
		await().atMost(Duration.ofSeconds(10)).pollInterval(Duration.ofMillis(10))
				.untilAsserted(() -> assertThat(membershipEventsOf(projectId)).hasSize(count));
		return membershipEventsOf(projectId);
	}

	public List<ProjectMembershipEvent> membershipEventsOf(long projectId) {
		return memberships.stream().filter(e -> e.projectId() == projectId).toList();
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
