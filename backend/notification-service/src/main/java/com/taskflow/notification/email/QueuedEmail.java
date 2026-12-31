package com.taskflow.notification.email;

import java.time.Instant;

import com.taskflow.notification.api.AccountEmail;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * The email for one notification: first waiting to be sent, then the record of what became of it. Emails about accounts are
 * only recorded, see {@link AccountEmailService}.
 */
@Entity
@Table(name = "email_log")
public class QueuedEmail {

	static final String NOTIFICATION = "NOTIFICATION";

	public enum Status {
		WAITING,
		/** Handed to the mail server, whose answer is not known yet. */
		SENDING,
		SENT,
		/** Not needed any more: the notification was read, or the account was deactivated. */
		SKIPPED,
		FAILED
	}

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	/** Null for an email about an account. */
	@Column(name = "notification_id", updatable = false)
	private Long notificationId;

	/** {@value #NOTIFICATION}, or the {@link AccountEmail.Kind} of an email about an account. */
	@Column(name = "kind", nullable = false, updatable = false, length = 20)
	private String kind;

	@Column(name = "recipient_user_id", nullable = false, updatable = false)
	private long recipientUserId;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 10)
	private Status status;

	@Column(name = "attempts", nullable = false)
	private int attempts;

	/** WAITING: when to send it. SENDING: until when the mail server may take. */
	@Column(name = "next_attempt_at", nullable = false)
	private Instant nextAttemptAt;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "sent_at")
	private Instant sentAt;

	@Column(name = "last_error", length = 200)
	private String lastError;

	protected QueuedEmail() {
		// for JPA
	}

	/** The email about an account that has been sent or given up. */
	static QueuedEmail aboutAccount(AccountEmail.Kind kind, long recipientUserId, Instant createdAt, int attempts, Status status,
			Instant now, String error) {
		QueuedEmail email = new QueuedEmail(null, recipientUserId, createdAt, now);
		email.kind = kind.name();
		email.status = status;
		email.attempts = attempts;
		email.sentAt = status == Status.SENT ? now : null;
		email.lastError = error;
		return email;
	}

	QueuedEmail(Long notificationId, long recipientUserId, Instant createdAt, Instant sendAt) {
		this.notificationId = notificationId;
		this.kind = NOTIFICATION;
		this.recipientUserId = recipientUserId;
		this.status = Status.WAITING;
		this.createdAt = createdAt;
		this.nextAttemptAt = sendAt;
	}

	public Long getId() {
		return id;
	}

	public Long getNotificationId() {
		return notificationId;
	}

	public long getRecipientUserId() {
		return recipientUserId;
	}

	public Status getStatus() {
		return status;
	}

	public int getAttempts() {
		return attempts;
	}

	public Instant getNextAttemptAt() {
		return nextAttemptAt;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getSentAt() {
		return sentAt;
	}

	public String getLastError() {
		return lastError;
	}
}
