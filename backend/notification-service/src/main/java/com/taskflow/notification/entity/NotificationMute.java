package com.taskflow.notification.entity;

import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

/** What one user has switched off of a notification type: the notification, only its email, or both. */
@Entity
@Table(name = "notification_mutes")
@IdClass(NotificationMute.Key.class)
public class NotificationMute {

	@Id
	@Column(name = "user_id", nullable = false, updatable = false)
	private long userId;

	@Id
	@Enumerated(EnumType.STRING)
	@Column(name = "type", nullable = false, updatable = false, length = 30)
	private NotificationType type;

	@Column(name = "in_app_off", nullable = false)
	private boolean inAppOff;

	@Column(name = "email_off", nullable = false)
	private boolean emailOff;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected NotificationMute() {
		// for JPA
	}

	public NotificationMute(long userId, NotificationType type, boolean inAppOff, boolean emailOff, Instant createdAt) {
		this.userId = userId;
		this.type = Objects.requireNonNull(type);
		this.inAppOff = inAppOff;
		this.emailOff = emailOff;
		this.createdAt = Objects.requireNonNull(createdAt);
	}

	public long getUserId() {
		return userId;
	}

	public NotificationType getType() {
		return type;
	}

	/** Switches off the notification, and with it its email. */
	public boolean isInAppOff() {
		return inAppOff;
	}

	public boolean isEmailOff() {
		return emailOff;
	}

	public void change(boolean inAppOff, boolean emailOff) {
		this.inAppOff = inAppOff;
		this.emailOff = emailOff;
	}

	public static class Key implements Serializable {

		private static final long serialVersionUID = 1L;

		private long userId;
		private NotificationType type;

		protected Key() {
		}

		public Key(long userId, NotificationType type) {
			this.userId = userId;
			this.type = type;
		}

		@Override
		public boolean equals(Object o) {
			return o instanceof Key k && k.userId == userId && k.type == type;
		}

		@Override
		public int hashCode() {
			return Objects.hash(userId, type);
		}
	}
}
