package com.taskflow.common.events;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.awaitility.Awaitility.await;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.awaitility.core.ConditionFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.transaction.support.TransactionTemplate;

import com.taskflow.common.audit.AuditAction;
import com.taskflow.common.audit.AuditEvent;
import com.taskflow.common.audit.AuditSubject;
import com.taskflow.common.error.Exceptions.BadRequestException;
import com.taskflow.common.error.Exceptions.ServiceUnavailableException;
import com.taskflow.common.jobs.JobLock;
import com.taskflow.common.jobs.Jobs;
import com.taskflow.common.redis.RedisAccess;
import com.taskflow.common.web.CorrelationIdFilter;
import com.taskflow.support.IntegrationTestSupport;

import tools.jackson.databind.json.JsonMapper;

/**
 * {@link OutgoingEvents} and {@link EventDispatcher} on the real table. They are the same in every service; they are tested
 * here because the shared library has no database. Each test has instances of its own, beside those of the running service.
 */
@ExtendWith(OutputCaptureExtension.class)
class OutboxTest extends IntegrationTestSupport {

	private static final OutboxProperties FAST = new OutboxProperties(Duration.ofHours(1), Duration.ofMillis(100),
			Duration.ofMillis(400), Duration.ofDays(3));

	@Autowired
	private TransactionTemplate tx;

	@Autowired
	private JsonMapper json;

	/** The one the service uses, with its Redis. */
	@Autowired
	private RedisAccess redis;

	private final Receiver receiver = new Receiver();
	private final List<EventDispatcher> dispatchers = new ArrayList<>();

	/** The notification service. */
	private static final class Receiver implements EventDelivery {

		private final List<String> arrived = new CopyOnWriteArrayList<>();
		private final List<String> requestIds = new CopyOnWriteArrayList<>();
		private final Set<String> eventIds = ConcurrentHashMap.newKeySet();
		private final Set<String> refused = ConcurrentHashMap.newKeySet();
		private final List<String> attempts = new CopyOnWriteArrayList<>();
		private volatile boolean down;

		@Override
		public void deliver(String eventId, EventKind kind, String body) {
			String name = JsonMapper.shared().readTree(body).get("subjectName").asString();
			attempts.add(name);
			if (down) {
				throw new ServiceUnavailableException();
			}
			if (refused.contains(name)) {
				throw new BadRequestException("Not like this.");
			}
			arrived.add(name);
			eventIds.add(eventId);
			requestIds.add(MDC.get(CorrelationIdFilter.MDC_KEY));
		}
	}

	@BeforeEach
	void emptyTable() {
		jdbc.update("DELETE FROM outgoing_events");
	}

	@AfterEach
	void stop() throws InterruptedException {
		for (EventDispatcher dispatcher : dispatchers) {
			dispatcher.destroy();
		}
		jdbc.update("DELETE FROM outgoing_events");
	}

	private OutgoingEvents events() {
		return new OutgoingEvents(jdbc, json, Clock.systemUTC());
	}

	/** An instance of a service that sends to {@link #receiver}. */
	private OutgoingEvents sending(OutboxProperties settings, Jobs jobs) {
		OutgoingEvents events = events();
		dispatchers.add(new EventDispatcher(events, receiver, jobs, settings, Clock.systemUTC()));
		return events;
	}

	private OutgoingEvents sending(OutboxProperties settings) {
		return sending(settings, jobs());
	}

	/** With a lock name of its own, to be left alone by the running service. */
	private Jobs jobs() {
		return new Jobs(new JobLock(redis, "outbox-test"), Clock.systemUTC());
	}

	private void publish(OutgoingEvents events, String... names) {
		tx.executeWithoutResult(status -> {
			for (String name : names) {
				events.on(event(name));
			}
		});
	}

	private static AuditEvent event(String name) {
		return new AuditEvent(AuditAction.TASK_CREATED, Instant.now(), 1L, AuditSubject.TASK, 1L, name, 1L, null, null, null);
	}

	private static ConditionFactory soon() {
		return await().atMost(Duration.ofSeconds(15)).pollInterval(Duration.ofMillis(10));
	}

	private long stored() {
		return jdbc.queryForObject("SELECT COUNT(*) FROM outgoing_events", Long.class);
	}

	// ---- Stored with the change ----

	@Test
	void anEventExistsExactlyIfItsChangeDoes() {
		OutgoingEvents events = events();
		tx.executeWithoutResult(status -> {
			events.on(event("undone"));
			status.setRollbackOnly();
		});
		assertThat(stored()).isZero();

		assertThatIllegalStateException().isThrownBy(() -> events.on(event("without a change")));

		publish(events, "done");
		assertThat(stored()).isEqualTo(1);
		assertThat(events.status()).satisfies(status -> {
			assertThat(status.waiting()).isEqualTo(1);
			assertThat(status.oldestSince()).isBetween(Instant.now().minusSeconds(30), Instant.now().plusSeconds(1));
			assertThat(status.failed()).isZero();
		});
	}

	@Test
	void eventsLeaveInOrderAndCarryTheRequestTheyComeFrom() {
		OutgoingEvents events = sending(FAST);
		MDC.put(CorrelationIdFilter.MDC_KEY, "request-4711");
		try {
			tx.executeWithoutResult(status -> {
				IntStream.range(0, 120).forEach(i -> events.on(event("event " + i))); // more than one batch
				assertThat(receiver.attempts).as("nothing leaves before the commit").isEmpty();
			});
		} finally {
			MDC.remove(CorrelationIdFilter.MDC_KEY);
		}
		soon().until(() -> stored() == 0);
		assertThat(receiver.arrived).containsExactlyElementsOf(IntStream.range(0, 120).mapToObj(i -> "event " + i).toList());
		assertThat(receiver.eventIds).hasSize(120);
		assertThat(new HashSet<>(receiver.requestIds)).containsExactly("request-4711");
	}

	@Test
	void whatWasLeftWhenTheServiceStoppedIsSentAfterTheNextStart() {
		publish(events(), "left behind");
		sending(FAST);
		dispatchers.get(0).start();
		soon().until(() -> stored() == 0);
		assertThat(receiver.arrived).containsExactly("left behind");
	}

	// ---- When something goes wrong ----

	@Test
	void oneEventTheReceiverRefusesDoesNotHoldUpTheOthers() {
		receiver.refused.add("strange");
		OutgoingEvents events = sending(FAST);
		publish(events, "first", "strange", "last");
		soon().until(() -> receiver.arrived.containsAll(List.of("first", "last")));
		soon().untilAsserted(() -> assertThat(jdbc.queryForObject("SELECT last_error FROM outgoing_events", String.class))
				.startsWith("Refused: 400"));

		receiver.refused.clear();
		soon().until(() -> stored() == 0);
		assertThat(receiver.arrived).containsExactly("first", "last", "strange");
	}

	@Test
	void whileTheReceiverIsDownFewAttemptsAreMadeAndNothingIsLost(CapturedOutput output) {
		Jobs jobs = jobs();
		OutgoingEvents events = sending(new OutboxProperties(Duration.ofHours(1), Duration.ofSeconds(1), Duration.ofMinutes(5),
				Duration.ofDays(3)), jobs);
		receiver.down = true;
		List<String> names = IntStream.range(0, 20).mapToObj(i -> "event " + i).toList();
		publish(events, names.toArray(String[]::new));

		soon().until(() -> !jobs.statuses().isEmpty());
		assertThat(jobs.statuses().get(0).failingSince()).isNotNull();
		assertThat(receiver.attempts).as("it does not try all twenty in vain").containsExactly("event 0", "event 1", "event 2");
		assertThat(stored()).isEqualTo(20);
		assertThat(output).contains("could not be sent and is repeated in 1 s");

		receiver.down = false;
		soon().until(() -> stored() == 0);
		assertThat(receiver.arrived).containsExactlyInAnyOrderElementsOf(names);
		soon().until(() -> jobs.statuses().get(0).failingSince() == null);
	}

	@Test
	void anEventThatNeverArrivesIsGivenUpAndStaysVisible(CapturedOutput output) {
		receiver.refused.add("hopeless");
		OutgoingEvents events = sending(new OutboxProperties(Duration.ofHours(1), Duration.ofMillis(50), Duration.ofMillis(50),
				Duration.ofMillis(300)));
		publish(events, "hopeless");
		soon().until(() -> events.status().failed() == 1);

		assertThat(events.status().waiting()).isZero();
		assertThat(output).contains("ERROR").contains("Gave up on event");
		int attempts = receiver.attempts.size();
		assertThat(attempts).isGreaterThan(1);
		assertThat(jdbc.queryForObject("SELECT attempts FROM outgoing_events", Integer.class)).isEqualTo(attempts);

		publish(events, "next");
		soon().until(() -> receiver.arrived.contains("next"));
		assertThat(receiver.attempts).as("not tried again").hasSize(attempts + 1);
	}

	@Test
	void theWaitDoublesUpToALimit() {
		OutboxProperties settings = new OutboxProperties(Duration.ofMinutes(1), Duration.ofSeconds(5), Duration.ofMinutes(2),
				Duration.ofDays(3));
		assertThat(Stream.of(1, 2, 3, 5, 6, 1000).map(settings::delayAfter)).containsExactly(Duration.ofSeconds(5),
				Duration.ofSeconds(10), Duration.ofSeconds(20), Duration.ofSeconds(80), Duration.ofMinutes(2), Duration.ofMinutes(2));
		assertThatIllegalArgumentException().isThrownBy(() -> new OutboxProperties(Duration.ZERO, Duration.ofSeconds(5),
				Duration.ofMinutes(2), Duration.ofDays(3)));
	}

	// ---- Several instances, and stopping ----

	@Test
	void twoInstancesDoNotSendTheSameEventTwice() {
		OutgoingEvents first = sending(FAST);
		OutgoingEvents second = sending(FAST);
		for (int i = 0; i < 25; i++) {
			publish(first, "first " + i);
			publish(second, "second " + i);
		}
		soon().until(() -> stored() == 0);
		assertThat(receiver.arrived).hasSize(50).doesNotHaveDuplicates();
	}

	@Test
	void stoppingFinishesTheEventBeingSentAndKeepsTheOthers() throws Exception {
		CountDownLatch sending = new CountDownLatch(1);
		CountDownLatch goOn = new CountDownLatch(1);
		List<String> arrived = new CopyOnWriteArrayList<>();
		OutgoingEvents events = events();
		EventDispatcher dispatcher = new EventDispatcher(events, (eventId, kind, body) -> {
			sending.countDown();
			boolean interrupted = false;
			while (true) {
				try {
					goOn.await();
					break;
				} catch (InterruptedException e) {
					interrupted = true; // a real call may or may not notice it
				}
			}
			arrived.add(eventId);
			if (interrupted) {
				Thread.currentThread().interrupt();
			}
		}, jobs(), FAST, Clock.systemUTC());
		publish(events, "one", "two");
		assertThat(sending.await(15, TimeUnit.SECONDS)).isTrue();

		Thread stopping = new Thread(() -> {
			try {
				dispatcher.destroy();
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		});
		stopping.start();
		soon().until(() -> stopping.getState() == Thread.State.TIMED_WAITING);
		goOn.countDown();
		stopping.join(15_000);

		assertThat(stopping.isAlive()).isFalse();
		assertThat(arrived).hasSize(1);
		assertThat(stored()).as("the second waits for the next start").isEqualTo(1);
	}
}
