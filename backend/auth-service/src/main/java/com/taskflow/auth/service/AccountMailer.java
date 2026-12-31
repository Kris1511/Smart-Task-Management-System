package com.taskflow.auth.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.taskflow.auth.entity.User;
import com.taskflow.common.error.ApiException;
import com.taskflow.common.internal.BackgroundSender;
import com.taskflow.notification.api.AccountEmail;
import com.taskflow.notification.api.AccountEmail.Kind;
import com.taskflow.notification.api.AccountEmails;

/**
 * Emails about accounts. They do not go through the table of outgoing events, because the codes and links in them must not be
 * stored. One that gets lost is asked for again.
 */
@Component
class AccountMailer implements DisposableBean {

	private static final Logger log = LoggerFactory.getLogger(AccountMailer.class);
	/** A notice is still worth something when it arrives late. */
	private static final Duration NOTICE_VALID = Duration.ofHours(1);

	private final AccountEmails emails;
	private final Clock clock;
	private final BackgroundSender background = new BackgroundSender("account-emails");

	AccountMailer(AccountEmails emails, Clock clock) {
		this.emails = emails;
		this.clock = clock;
	}

	/** @throws ApiException if TaskFlow cannot send emails, or does not know at the moment */
	void requireAvailable() {
		emails.requireAvailable();
	}

	/** Returns when the notification service has the email. */
	void send(AccountEmail email) {
		emails.send(email);
	}

	/** Does the work and sends its email later. False if there is too much to do already. */
	boolean inBackground(String description, Runnable work) {
		return background.send(description, work);
	}

	/** Call it in the transaction of the change. */
	void passwordChanged(User user) {
		notifyAfterCommit(user, Kind.PASSWORD_CHANGED);
	}

	/** Call it in the transaction of the change. */
	void twoFactorOff(User user) {
		notifyAfterCommit(user, Kind.TWO_FACTOR_OFF);
	}

	private void notifyAfterCommit(User user, Kind kind) {
		AccountEmail email = new AccountEmail(kind, user.getId(), user.getEmail(), user.getFullName(), null,
				Instant.now(clock).plus(NOTICE_VALID));
		TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
			@Override
			public void afterCommit() {
				background.send(email.toString(), () -> sendNotice(email));
			}
		});
	}

	private void sendNotice(AccountEmail email) {
		try {
			emails.send(email);
		}
		catch (ApiException e) {
			if (!AccountEmails.NOT_SET_UP.equals(e.getCode())) {
				throw e;
			}
			log.debug("No {}: emails are not set up", email);
		}
	}

	@Override
	public void destroy() {
		background.close();
	}
}
