package com.taskflow.notification.email;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.concurrent.CustomizableThreadFactory;
import org.springframework.stereotype.Service;

import com.taskflow.common.error.ApiException;
import com.taskflow.common.error.Exceptions.ServiceUnavailableException;
import com.taskflow.notification.api.AccountEmail;
import com.taskflow.notification.api.AccountEmails;
import com.taskflow.notification.email.MailNotSentException.Reason;
import com.taskflow.notification.email.QueuedEmail.Status;

/**
 * Sends emails about accounts. Unlike {@link EmailQueue} it keeps them in memory only, because of the codes and links in them:
 * the database learns that an email was sent, not what it said. If this service stops in between, the person asks again.
 *
 * <p>People wait for these emails, so they are sent at once, and repeated soon when the mail server is away.
 */
@Service
public class AccountEmailService implements AccountEmails, DisposableBean {

	private static final Logger log = LoggerFactory.getLogger(AccountEmailService.class);

	/** So that an outage of the mail server cannot use up memory. */
	static final int MAX_WAITING = 200;
	/** Before the second attempt, the third, and so on. */
	private static final List<Duration> PAUSES = List.of(Duration.ofSeconds(5), Duration.ofSeconds(20), Duration.ofSeconds(60));
	private static final long SHUTDOWN_SECONDS = 10;

	private final EmailSettings settings;
	private final AccountEmailRenderer renderer;
	private final Mailer mailer;
	private final EmailRepository emails;
	private final Clock clock;
	private final List<Duration> pauses;
	private final AtomicInteger waiting = new AtomicInteger();
	/** Several, because one slow delivery must not hold up everybody else's sign-in. */
	private final ScheduledThreadPoolExecutor workers = new ScheduledThreadPoolExecutor(3, new CustomizableThreadFactory("account-email-"));

	static class EmailNotSetUpException extends ApiException {
		EmailNotSetUpException() {
			super(HttpStatus.CONFLICT, NOT_SET_UP, "TaskFlow cannot send emails, because no mail server is set up. Please ask your administrator.");
		}
	}

	@Autowired
	AccountEmailService(EmailSettings settings, AccountEmailRenderer renderer, Mailer mailer, EmailRepository emails, Clock clock) {
		this(settings, renderer, mailer, emails, clock, PAUSES);
	}

	AccountEmailService(EmailSettings settings, AccountEmailRenderer renderer, Mailer mailer, EmailRepository emails, Clock clock,
			List<Duration> pauses) {
		this.settings = settings;
		this.renderer = renderer;
		this.mailer = mailer;
		this.emails = emails;
		this.clock = clock;
		this.pauses = pauses;
		workers.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
	}

	@Override
	public void requireAvailable() {
		if (!settings.enabled()) {
			throw new EmailNotSetUpException();
		}
	}

	@Override
	public void send(AccountEmail email) {
		requireAvailable();
		if (waiting.incrementAndGet() > MAX_WAITING) {
			waiting.decrementAndGet();
			log.warn("Refused {}: {} are waiting already", email, MAX_WAITING);
			throw new ServiceUnavailableException();
		}
		later(email, Instant.now(clock), 1, Duration.ZERO, MDC.getCopyOfContextMap()); // the request ID goes with it
	}

	private void later(AccountEmail email, Instant acceptedAt, int attempt, Duration delay, Map<String, String> logContext) {
		try {
			workers.schedule(() -> run(email, acceptedAt, attempt, logContext), delay.toMillis(), TimeUnit.MILLISECONDS);
		} catch (RejectedExecutionException e) {
			waiting.decrementAndGet();
			throw new ServiceUnavailableException(); // stopping
		}
	}

	private void run(AccountEmail email, Instant acceptedAt, int attempt, Map<String, String> logContext) {
		if (logContext != null) {
			MDC.setContextMap(logContext);
		}
		boolean again = false;
		try {
			mailer.send(email.address(), renderer.render(email));
			finish(email, acceptedAt, attempt, Status.SENT, null);
		} catch (MailNotSentException e) {
			Duration pause = attempt <= pauses.size() ? pauses.get(attempt - 1) : null;
			again = e.reason() != Reason.FINAL && pause != null && Instant.now(clock).plus(pause).isBefore(email.validUntil());
			if (again) {
				log.warn("{} was not sent yet, next attempt in {} s: {}", email, pause.toSeconds(), e.getMessage());
				later(email, acceptedAt, attempt + 1, pause, logContext);
			} else {
				log.error("{} was not sent: {}", email, e.getMessage());
				finish(email, acceptedAt, attempt, Status.FAILED, e.getMessage());
			}
		} catch (RuntimeException e) {
			log.error("{} was not sent", email, e);
		} finally {
			if (!again) {
				waiting.decrementAndGet();
			}
			MDC.clear();
		}
	}

	private void finish(AccountEmail email, Instant acceptedAt, int attempts, Status status, String error) {
		try {
			emails.save(QueuedEmail.aboutAccount(email.kind(), email.userId(), acceptedAt, attempts, status, Instant.now(clock), error));
		} catch (RuntimeException e) {
			log.warn("{} is missing in the log of emails; its result was {}", email, status, e);
		}
	}

	/** Finishes the emails it is sending. Those that wait for another attempt are lost. */
	@Override
	public void destroy() throws InterruptedException {
		workers.shutdown();
		if (!workers.awaitTermination(SHUTDOWN_SECONDS, TimeUnit.SECONDS)) {
			log.warn("Stopped while an email about an account was being sent");
		}
	}
}
