package com.taskflow.common.events;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.slf4j.MDC;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import tools.jackson.databind.json.JsonMapper;

import com.taskflow.common.audit.AuditEvent;
import com.taskflow.common.web.CorrelationIdFilter;
import com.taskflow.project.api.ProjectMembershipEvent;
import com.taskflow.task.api.TaskNotificationEvent;

/**
 * Events for the notification service that must not get lost, kept in the table {@code outgoing_events} until they have
 * arrived. An event is stored in the transaction of the change it is about: it exists exactly if the change does, also when
 * the notification service is down or this service stops right afterwards. {@link EventDispatcher} sends them.
 */
public class OutgoingEvents {

	/** An event that waits to be sent. */
	record Stored(long id, String eventId, EventKind kind, String payload, String requestId, Instant createdAt, int attempts) {
	}

	/**
	 * @param waiting      events on their way
	 * @param oldestSince  since when the oldest of them waits; null if there is none
	 * @param failed       events that were given up
	 */
	public record QueueStatus(long waiting, Instant oldestSince, long failed) {
	}

	private final JdbcTemplate jdbc;
	private final JsonMapper json;
	private final Clock clock;
	private volatile Runnable committed = () -> {
	};

	public OutgoingEvents(JdbcTemplate jdbc, JsonMapper json, Clock clock) {
		this.jdbc = jdbc;
		this.json = json;
		this.clock = clock;
	}

	/** Called after every commit that stored events. */
	void onCommit(Runnable action) {
		committed = action;
	}

	@EventListener
	public void on(TaskNotificationEvent event) {
		add(EventKind.TASK, event);
	}

	@EventListener
	public void on(ProjectMembershipEvent event) {
		add(EventKind.MEMBERSHIP, event);
	}

	@EventListener
	public void on(AuditEvent event) {
		add(EventKind.AUDIT, event);
	}

	private void add(EventKind kind, Object payload) {
		if (!TransactionSynchronizationManager.isActualTransactionActive()) {
			throw new IllegalStateException("An event can only be published in the transaction of the change it is about");
		}
		LocalDateTime now = utc(Instant.now(clock));
		jdbc.update("""
				INSERT INTO outgoing_events (event_id, kind, payload, request_id, created_at, next_attempt_at)
				VALUES (?, ?, ?, ?, ?, ?)""", UUID.randomUUID().toString(), kind.name(), json.writeValueAsString(payload),
				MDC.get(CorrelationIdFilter.MDC_KEY), now, now);
		TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
			@Override
			public void afterCommit() {
				committed.run();
			}
		});
	}

	/** Those to send now, oldest first. */
	List<Stored> due(int limit) {
		return jdbc.query("""
				SELECT id, event_id, kind, payload, request_id, created_at, attempts FROM outgoing_events
				WHERE failed_at IS NULL AND next_attempt_at <= ? ORDER BY id LIMIT ?""",
				(row, i) -> new Stored(row.getLong(1), row.getString(2), EventKind.valueOf(row.getString(3)), row.getString(4),
						row.getString(5), instant(row.getObject(6, LocalDateTime.class)), row.getInt(7)),
				utc(Instant.now(clock)), limit);
	}

	void sent(Stored event) {
		jdbc.update("DELETE FROM outgoing_events WHERE id = ?", event.id());
	}

	void postpone(Stored event, Instant until, String error) {
		jdbc.update("UPDATE outgoing_events SET attempts = attempts + 1, next_attempt_at = ?, last_error = ? WHERE id = ?",
				utc(until), error, event.id());
	}

	void giveUp(Stored event, String error) {
		jdbc.update("UPDATE outgoing_events SET attempts = attempts + 1, failed_at = ?, last_error = ? WHERE id = ?",
				utc(Instant.now(clock)), error, event.id());
	}

	/** The receiver is back: do not wait any longer for the next attempts. */
	void retryAllNow() {
		LocalDateTime now = utc(Instant.now(clock));
		jdbc.update("UPDATE outgoing_events SET next_attempt_at = ? WHERE failed_at IS NULL AND next_attempt_at > ?", now, now);
	}

	public QueueStatus status() {
		return jdbc.queryForObject("""
				SELECT COUNT(CASE WHEN failed_at IS NULL THEN 1 END), MIN(CASE WHEN failed_at IS NULL THEN created_at END),
				       COUNT(failed_at) FROM outgoing_events""",
				(row, i) -> new QueueStatus(row.getLong(1), instant(row.getObject(2, LocalDateTime.class)), row.getLong(3)));
	}

	/** DATETIME columns hold UTC. A LocalDateTime is passed on as it is, whatever the time zones of the driver and the JVM. */
	private static LocalDateTime utc(Instant instant) {
		return LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
	}

	private static Instant instant(LocalDateTime utc) {
		return utc == null ? null : utc.toInstant(ZoneOffset.UTC);
	}
}
