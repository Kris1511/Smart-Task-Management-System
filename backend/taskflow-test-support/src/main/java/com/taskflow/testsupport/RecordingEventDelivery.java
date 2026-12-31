package com.taskflow.testsupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;
import java.util.function.Supplier;

import org.awaitility.core.ConditionFactory;
import org.slf4j.MDC;
import org.springframework.context.annotation.Primary;

import com.taskflow.common.audit.AuditEvent;
import com.taskflow.common.error.Exceptions.ServiceUnavailableException;
import com.taskflow.common.events.EventDelivery;
import com.taskflow.common.events.EventKind;
import com.taskflow.common.web.CorrelationIdFilter;
import com.taskflow.project.api.ProjectMembershipEvent;
import com.taskflow.task.api.TaskNotificationEvent;

import tools.jackson.databind.json.JsonMapper;

/**
 * Stands in for the notification service and records the events it is sent. The real delivery is tested against the real
 * endpoints in the notification service. Events arrive in the background, so tests wait for them.
 */
@Primary
public class RecordingEventDelivery implements EventDelivery {

	/** @param payload a {@code TaskNotificationEvent}, {@code ProjectMembershipEvent} or {@code AuditEvent} */
	public record Arrived(String eventId, Object payload, String requestId) {
	}

	private final JsonMapper json = JsonMapper.builder().build();
	private final List<Arrived> arrived = new CopyOnWriteArrayList<>();
	private final AtomicInteger refused = new AtomicInteger();
	private volatile boolean reachable = true;

	@Override
	public void deliver(String eventId, EventKind kind, String body) {
		if (!reachable) {
			refused.incrementAndGet();
			throw new ServiceUnavailableException();
		}
		arrived.add(new Arrived(eventId, json.readValue(body, kind.payloadType()), MDC.get(CorrelationIdFilter.MDC_KEY)));
	}

	/** {@code false} = behave as if the notification service were down. Reset it in a {@code finally}. */
	public void setReachable(boolean reachable) {
		refused.set(0);
		this.reachable = reachable;
	}

	/** Waits until {@code count} events have been refused since the service went "down". */
	public void awaitRefusals(int count) {
		soon().until(() -> refused.get() >= count);
	}

	/** Waits until exactly {@code count} events of the task have arrived and returns them in order of arrival. */
	public List<TaskNotificationEvent> awaitTaskEvents(long taskId, int count) {
		return awaitExactly(count, () -> taskEventsOf(taskId));
	}

	public List<TaskNotificationEvent> taskEventsOf(long taskId) {
		return of(TaskNotificationEvent.class, e -> e.taskId() == taskId);
	}

	/** Waits until exactly {@code count} membership events of the project have arrived, and returns them in order. */
	public List<ProjectMembershipEvent> awaitMembershipEvents(long projectId, int count) {
		return awaitExactly(count, () -> of(ProjectMembershipEvent.class, e -> e.projectId() == projectId));
	}

	/** Waits until exactly {@code count} matching records for the audit log have arrived, and returns them in order. */
	public List<AuditEvent> awaitAudit(int count, Predicate<AuditEvent> which) {
		return awaitExactly(count, () -> auditOf(which));
	}

	public List<AuditEvent> auditOf(Predicate<AuditEvent> which) {
		return of(AuditEvent.class, which);
	}

	public List<Arrived> arrived() {
		return List.copyOf(arrived);
	}

	private <T> List<T> of(Class<T> type, Predicate<T> which) {
		return arrived.stream().map(Arrived::payload).filter(type::isInstance).map(type::cast).filter(which).toList();
	}

	private static <T> List<T> awaitExactly(int count, Supplier<List<T>> what) {
		soon().untilAsserted(() -> assertThat(what.get()).hasSize(count));
		return what.get();
	}

	private static ConditionFactory soon() {
		return await().atMost(Duration.ofSeconds(10)).pollInterval(Duration.ofMillis(10));
	}
}
