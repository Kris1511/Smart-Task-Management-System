package com.taskflow.notification.dto;

import java.time.Instant;
import java.util.List;

import com.taskflow.notification.entity.NotificationType;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class NotificationDtos {

	private NotificationDtos() {
	}

	/** {@code referenceType} is "TASK" or "PROJECT" (with its ID in {@code referenceId}) or null. */
	public record NotificationResponse(long id, NotificationType type, String title, String message,
			String referenceType, Long referenceId, boolean read, Instant createdAt) {
	}

	public record UnreadCount(long count) {
	}

	public record MarkAllReadResult(int updated) {
	}

	/** One notification type and whether the caller receives it. {@code optional} = false: always on. */
	public record Preference(NotificationType type, boolean enabled, boolean optional) {
	}

	public record PreferenceChange(@NotNull NotificationType type, boolean enabled) {
	}

	/** Only the listed types change; the others keep their current setting. */
	public record UpdatePreferencesRequest(@NotNull @Size(max = 20) List<@Valid @NotNull PreferenceChange> preferences) {
	}
}
