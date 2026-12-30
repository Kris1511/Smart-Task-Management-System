package com.taskflow.notification.web;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.taskflow.common.security.CurrentUser;
import com.taskflow.common.web.PageResponse;
import com.taskflow.notification.dto.NotificationDtos.MarkAllReadResult;
import com.taskflow.notification.dto.NotificationDtos.NotificationResponse;
import com.taskflow.notification.dto.NotificationDtos.Preference;
import com.taskflow.notification.dto.NotificationDtos.UnreadCount;
import com.taskflow.notification.dto.NotificationDtos.UpdatePreferencesRequest;
import com.taskflow.notification.service.NotificationPreferenceService;
import com.taskflow.notification.service.NotificationService;

import jakarta.validation.Valid;

/** /api/notifications — FR-08. Always the caller's own notifications. */
@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

	private final NotificationService notifications;
	private final NotificationPreferenceService preferences;

	public NotificationController(NotificationService notifications, NotificationPreferenceService preferences) {
		this.notifications = notifications;
		this.preferences = preferences;
	}

	@GetMapping
	public PageResponse<NotificationResponse> list(
			@RequestParam(defaultValue = "false") boolean unread,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size,
			CurrentUser actor) {
		return notifications.list(unread, page, size, actor);
	}

	@GetMapping("/unread-count")
	public UnreadCount unreadCount(CurrentUser actor) {
		return notifications.unreadCount(actor);
	}

	@PatchMapping("/{id}/read")
	public NotificationResponse markRead(@PathVariable long id, CurrentUser actor) {
		return notifications.markRead(id, actor);
	}

	@PatchMapping("/{id}/unread")
	public NotificationResponse markUnread(@PathVariable long id, CurrentUser actor) {
		return notifications.markUnread(id, actor);
	}

	@PostMapping("/read-all")
	public MarkAllReadResult markAllRead(CurrentUser actor) {
		return notifications.markAllRead(actor);
	}

	/** Which notification types the caller receives. */
	@GetMapping("/preferences")
	public List<Preference> preferences(CurrentUser actor) {
		return preferences.preferences(actor);
	}

	@PutMapping("/preferences")
	public List<Preference> updatePreferences(@Valid @RequestBody UpdatePreferencesRequest request, CurrentUser actor) {
		return preferences.update(request.preferences(), actor);
	}
}
