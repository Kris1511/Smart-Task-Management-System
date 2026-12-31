package com.taskflow.support;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.awaitility.Awaitility;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpStatus;

import com.taskflow.auth.entity.User;
import com.taskflow.common.error.ApiException;
import com.taskflow.notification.api.AccountEmail;
import com.taskflow.notification.api.AccountEmail.Kind;
import com.taskflow.notification.api.AccountEmails;

/**
 * Stands in for the notification service and keeps the emails about accounts. The real one is tested against the real client in
 * the notification service.
 */
@Primary
public class RecordingAccountEmails implements AccountEmails {

	private static class NotSetUpException extends ApiException {
		NotSetUpException() {
			super(HttpStatus.CONFLICT, NOT_SET_UP, "TaskFlow cannot send emails.");
		}
	}

	private final List<AccountEmail> sent = new CopyOnWriteArrayList<>();
	private volatile boolean setUp = true;

	/** {@code false} = behave as if there were no mail server. Reset it in a {@code finally}. */
	public void setSetUp(boolean setUp) {
		this.setUp = setUp;
	}

	@Override
	public void requireAvailable() {
		if (!setUp) {
			throw new NotSetUpException();
		}
	}

	@Override
	public void send(AccountEmail email) {
		requireAvailable();
		sent.add(email);
	}

	public List<AccountEmail> to(User user) {
		return sent.stream().filter(email -> email.userId() == user.getId()).toList();
	}

	/** The email the person got last. */
	public AccountEmail last(User user) {
		List<AccountEmail> all = to(user);
		return all.get(all.size() - 1);
	}

	/** Waits for the first email of this kind; some are sent in the background. */
	public AccountEmail await(User user, Kind kind) {
		return await(user, kind, 1).get(0);
	}

	public List<AccountEmail> await(User user, Kind kind, int count) {
		return Awaitility.await().atMost(Duration.ofSeconds(10)).pollInterval(Duration.ofMillis(10))
				.until(() -> to(user).stream().filter(email -> email.kind() == kind).toList(), found -> found.size() >= count);
	}
}
