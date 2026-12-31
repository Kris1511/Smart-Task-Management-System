package com.taskflow.common.events;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;

import com.taskflow.common.error.ApiException;
import com.taskflow.common.error.Exceptions.ServiceUnavailableException;
import com.taskflow.common.events.OutgoingEvents.Stored;
import com.taskflow.common.jobs.Jobs;
import com.taskflow.common.web.CorrelationIdFilter;

/**
 * Sends the {@link OutgoingEvents}, in the background and in the order they were stored, and repeats those that did not
 * arrive. An event can arrive twice, or after a later one when it had to be repeated; the receiver copes with both.
 */
public class EventDispatcher implements DisposableBean {

	private static final Logger log = LoggerFactory.getLogger(EventDispatcher.class);
	static final String JOB = "outgoing-events";
	private static final Duration LOCK_TIME = Duration.ofMinutes(1);
	/** Leaves the last call time to end before the lock does. */
	private static final Duration WORK_TIME = Duration.ofSeconds(40);
	private static final int BATCH = 50;
	/** After so many failures in a row the notification service counts as down. One bad event must not stop the others. */
	private static final int MAX_FAILURES_IN_A_ROW = 3;
	private static final Duration SHUTDOWN_TIME = Duration.ofSeconds(10);

	private final OutgoingEvents events;
	private final EventDelivery delivery;
	private final Jobs jobs;
	private final OutboxProperties settings;
	private final Clock clock;
	private final AtomicBoolean waiting = new AtomicBoolean();
	private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor(task -> {
		Thread thread = new Thread(task, JOB);
		thread.setDaemon(true);
		return thread;
	});
	private volatile boolean stopping;
	/** Only the worker uses it. */
	private boolean receiverWasDown;

	public EventDispatcher(OutgoingEvents events, EventDelivery delivery, Jobs jobs, OutboxProperties settings, Clock clock) {
		this.events = events;
		this.delivery = delivery;
		this.jobs = jobs;
		this.settings = settings;
		this.clock = clock;
		events.onCommit(this::wake);
	}

	@EventListener(ApplicationReadyEvent.class)
	void start() {
		wake(); // what was left when the service stopped
		long interval = settings.pollInterval().toMillis();
		worker.scheduleWithFixedDelay(this::wake, interval, interval, TimeUnit.MILLISECONDS);
	}

	/** Returns at once; any number of calls before the worker gets to it lead to one run. */
	void wake() {
		if (!stopping && waiting.compareAndSet(false, true)) {
			later(Duration.ZERO, () -> {
				waiting.set(false); // first: an event stored from here on may be missing in what this run reads
				if (!jobs.run(JOB, LOCK_TIME, this::sendDue)) {
					later(Duration.ofSeconds(1), this::wake);
				}
			});
		}
	}

	private void later(Duration delay, Runnable task) {
		try {
			worker.schedule(task, delay.toMillis(), TimeUnit.MILLISECONDS);
		} catch (RejectedExecutionException e) {
			log.debug("Stopping; the remaining events are sent after the next start");
		}
	}

	private int sendDue() {
		Instant end = Instant.now(clock).plus(WORK_TIME);
		int sent = 0;
		int failuresInARow = 0;
		boolean receiverIsDown = false;
		for (List<Stored> due = events.due(BATCH); !due.isEmpty() && failuresInARow < MAX_FAILURES_IN_A_ROW;
				due = events.due(BATCH)) {
			for (Stored event : due) {
				if (stopping) {
					return sent;
				}
				if (Instant.now(clock).isAfter(end)) {
					wake(); // somebody else may go on
					return sent;
				}
				try {
					send(event);
					sent++;
					failuresInARow = 0;
					if (receiverWasDown) {
						receiverWasDown = false;
						events.retryAllNow();
					}
				} catch (ServiceUnavailableException e) {
					failed(event, "The notification service was not available");
					receiverIsDown = true;
					if (++failuresInARow >= MAX_FAILURES_IN_A_ROW) {
						break;
					}
				} catch (ApiException e) {
					failed(event, "Refused: " + e.getStatus().value() + " " + e.getCode());
				}
			}
		}
		if (receiverIsDown) {
			receiverWasDown = true;
			throw new ServiceUnavailableException(); // for the state of the job
		}
		return sent;
	}

	private void send(Stored event) {
		String jobId = MDC.get(CorrelationIdFilter.MDC_KEY);
		if (event.requestId() != null) {
			MDC.put(CorrelationIdFilter.MDC_KEY, event.requestId()); // the request that caused it
		}
		try {
			delivery.deliver(event.eventId(), event.kind(), event.payload());
		} finally {
			MDC.put(CorrelationIdFilter.MDC_KEY, jobId);
		}
		events.sent(event);
	}

	private void failed(Stored event, String error) {
		Instant now = Instant.now(clock);
		if (event.createdAt().plus(settings.giveUpAfter()).isBefore(now)) {
			log.error("Gave up on event {} ({}) after {} attempts: {}", event.eventId(), event.kind(), event.attempts() + 1, error);
			events.giveUp(event, error);
			return;
		}
		Duration delay = settings.delayAfter(event.attempts() + 1);
		log.warn("Event {} ({}) could not be sent and is repeated in {} s: {}", event.eventId(), event.kind(),
				Math.max(1, delay.toSeconds()), error);
		events.postpone(event, now.plus(delay), error);
		later(delay.plusMillis(50), this::wake);
	}

	/** Finishes the event it is sending. The others stay in the table for the next start. */
	@Override
	public void destroy() throws InterruptedException {
		stopping = true;
		worker.shutdownNow().clear();
		if (!worker.awaitTermination(SHUTDOWN_TIME.toMillis(), TimeUnit.MILLISECONDS)) {
			log.warn("An event was still being sent when the service stopped; it is sent again after the next start");
		}
	}
}
