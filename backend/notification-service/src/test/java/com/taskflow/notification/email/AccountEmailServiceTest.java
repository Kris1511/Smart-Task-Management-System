package com.taskflow.notification.email;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import com.taskflow.common.error.Exceptions.ServiceUnavailableException;
import com.taskflow.notification.api.AccountEmail;
import com.taskflow.notification.api.AccountEmail.Kind;
import com.taskflow.notification.email.EmailSettings.Security;
import com.taskflow.notification.email.MailNotSentException.Reason;
import com.taskflow.notification.email.QueuedEmail.Status;

/** What happens when the mail server does not take an email about an account at once. */
@ExtendWith(OutputCaptureExtension.class)
class AccountEmailServiceTest {

	/** The answers of the mail server, in order; when there are none left, it accepts everything. */
	private final ConcurrentLinkedQueue<Reason> refusals = new ConcurrentLinkedQueue<>();
	private final AtomicInteger attempts = new AtomicInteger();
	private final CountDownLatch open = new CountDownLatch(1);
	private volatile boolean blocked;
	private final List<QueuedEmail> logged = new CopyOnWriteArrayList<>();
	private AccountEmailService service;

	@BeforeEach
	void start() {
		EmailRepository repository = mock();
		when(repository.save(any())).thenAnswer(call -> {
			logged.add(call.getArgument(0));
			return call.getArgument(0);
		});
		Mailer mailer = (address, email) -> {
			attempts.incrementAndGet();
			if (blocked) {
				waitUntilOpen();
			}
			Reason reason = refusals.poll();
			if (reason != null) {
				throw new MailNotSentException(reason, "Test: " + reason, null);
			}
		};
		EmailSettings settings = EmailSettingsTest.settings("mail.test", 587, "", "", Security.STARTTLS, "no-reply@example.com",
				"https://app.example.com");
		service = new AccountEmailService(settings, mock(), mailer, repository, Clock.systemUTC(),
				List.of(Duration.ofMillis(20), Duration.ofMillis(20), Duration.ofMillis(20)));
	}

	private void waitUntilOpen() {
		try {
			open.await();
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	@AfterEach
	void stop() throws InterruptedException {
		open.countDown();
		service.destroy();
	}

	private static AccountEmail code(Duration valid) {
		return new AccountEmail(Kind.SIGN_IN_CODE, 7, "anna@example.com", "Anna Example", "482913", Instant.now().plus(valid));
	}

	private QueuedEmail result() {
		await().atMost(Duration.ofSeconds(10)).until(() -> !logged.isEmpty());
		return logged.get(0);
	}

	@Test
	void itIsTriedAgainSoon() {
		refusals.addAll(List.of(Reason.SERVER_UNAVAILABLE, Reason.TRY_LATER));

		service.send(code(Duration.ofMinutes(10)));

		assertThat(result().getStatus()).isEqualTo(Status.SENT);
		assertThat(result().getAttempts()).isEqualTo(3);
	}

	@Test
	void afterFourAttemptsItIsGivenUp(CapturedOutput output) {
		refusals.addAll(List.of(Reason.TRY_LATER, Reason.TRY_LATER, Reason.TRY_LATER, Reason.TRY_LATER));

		service.send(code(Duration.ofMinutes(10)));

		assertThat(result().getStatus()).isEqualTo(Status.FAILED);
		assertThat(attempts).hasValue(4);
		assertThat(output).contains("SIGN_IN_CODE", "userId=7").doesNotContain("482913", "anna@example.com", "Anna");
	}

	@Test
	void whatTheServerRefusesIsNotRepeated() {
		refusals.add(Reason.FINAL);

		service.send(code(Duration.ofMinutes(10)));

		assertThat(result().getStatus()).isEqualTo(Status.FAILED);
		assertThat(attempts).hasValue(1);
	}

	@Test
	void aCodeThatHasExpiredIsNotSentLater() {
		refusals.add(Reason.SERVER_UNAVAILABLE);

		service.send(code(Duration.ofMillis(10)));

		assertThat(result().getStatus()).isEqualTo(Status.FAILED);
		assertThat(attempts).hasValue(1);
	}

	@Test
	void tooManyAtOnceAreRefusedUntilThereIsRoom() {
		blocked = true;
		for (int i = 0; i < AccountEmailService.MAX_WAITING; i++) {
			service.send(code(Duration.ofMinutes(10)));
		}
		assertThatThrownBy(() -> service.send(code(Duration.ofMinutes(10)))).isInstanceOf(ServiceUnavailableException.class);

		blocked = false;
		open.countDown();
		await().atMost(Duration.ofSeconds(10)).until(() -> logged.size() == AccountEmailService.MAX_WAITING);
		service.send(code(Duration.ofMinutes(10)));
		await().atMost(Duration.ofSeconds(10)).until(() -> logged.size() == AccountEmailService.MAX_WAITING + 1);
	}
}
