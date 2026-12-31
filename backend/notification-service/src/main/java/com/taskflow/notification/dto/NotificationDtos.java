package com.taskflow.notification.dto;

import java.time.Instant;
import java.util.List;

import com.taskflow.notification.entity.NotificationType;

import io.swagger.v3.oas.annotations.media.Schema;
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

	/**
	 * One notification type and whether the caller receives it. {@code optional} = false: always on. {@code email}: whether it
	 * is also sent by email; null if there is no email for this type, or if this server sends none.
	 */
	public record Preference(NotificationType type, boolean enabled, boolean optional, Boolean email) {
	}

	/** {@code email} = null leaves that setting as it is. */
	public record PreferenceChange(
			@Schema(example = "TASK_DUE_SOON") @NotNull NotificationType type,
			@Schema(example = "true") boolean enabled,
			@Schema(example = "false") Boolean email) {
	}

	/** Only the listed types change; the others keep their current setting. */
	public record UpdatePreferencesRequest(@NotNull @Size(max = 20) List<@Valid @NotNull PreferenceChange> preferences) {
	}
}
