package com.taskflow.notification.entity;

import java.time.Instant;
import java.util.Objects;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** An in-app notification for one user. {@code referenceType}/{@code referenceId} point to e.g. a task. */
@Entity
@Table(name = "notifications")
public class Notification {

	public static final String REFERENCE_TASK = "TASK";
	public static final String REFERENCE_PROJECT = "PROJECT";

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "recipient_user_id", nullable = false, updatable = false)
	private long recipientUserId;

	@Enumerated(EnumType.STRING)
	@Column(name = "type", nullable = false, updatable = false, length = 30)
	private NotificationType type;

	@Column(name = "title", nullable = false, updatable = false, length = 120)
	private String title;

	@Column(name = "message", nullable = false, updatable = false, length = 500)
	private String message;

	@Column(name = "reference_type", updatable = false, length = 20)
	private String referenceType;

	@Column(name = "reference_id", updatable = false)
	private Long referenceId;

	@Column(name = "is_read", nullable = false)
	private boolean read;

	@Column(name = "read_at")
	private Instant readAt;

	@Column(name = "dedupe_key", updatable = false, length = 100)
	private String dedupeKey;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected Notification() {
		// for JPA
	}

	public Notification(long recipientUserId, NotificationType type, String title, String message,
			String referenceType, Long referenceId, String dedupeKey, Instant createdAt) {
		this.recipientUserId = recipientUserId;
		this.type = Objects.requireNonNull(type);
		this.title = Objects.requireNonNull(title);
		this.message = Objects.requireNonNull(message);
		this.referenceType = referenceType;
		this.referenceId = referenceId;
		this.dedupeKey = dedupeKey;
		this.createdAt = Objects.requireNonNull(createdAt);
	}

	/** Idempotent: the first read time is kept. */
	public void markRead(Instant at) {
		if (!read) {
			read = true;
			readAt = at;
		}
	}

	public void markUnread() {
		read = false;
		readAt = null;
	}

	public Long getId() {
		return id;
	}

	public long getRecipientUserId() {
		return recipientUserId;
	}

	public NotificationType getType() {
		return type;
	}

	public String getTitle() {
		return title;
	}

	public String getMessage() {
		return message;
	}

	public String getReferenceType() {
		return referenceType;
	}

	public Long getReferenceId() {
		return referenceId;
	}

	public boolean isRead() {
		return read;
	}

	public Instant getReadAt() {
		return readAt;
	}

	/** A second notification with the same key cannot be stored. */
	public String getDedupeKey() {
		return dedupeKey;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}
}
