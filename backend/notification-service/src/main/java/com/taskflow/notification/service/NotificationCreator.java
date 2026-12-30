package com.taskflow.notification.service;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Component;

import com.taskflow.auth.api.UserSummary;
import com.taskflow.notification.entity.Notification;
import com.taskflow.notification.entity.NotificationType;
import com.taskflow.notification.live.LiveUpdates;
import com.taskflow.notification.repository.NotificationRepository;

/** Stores notifications and shows them at once to the recipients who have the web app open. */
@Component
class NotificationCreator {

	static final int MAX_MESSAGE = 500;

	private final NotificationRepository notifications;
	private final NotificationPreferenceService preferences;
	private final LiveUpdates live;
	private final Clock clock;

	/** What the notification says and what it opens; {@code referenceType} and {@code referenceId} may be null. */
	record Content(NotificationType type, String title, String message, String referenceType, Long referenceId) {
	}

	NotificationCreator(NotificationRepository notifications, NotificationPreferenceService preferences, LiveUpdates live,
			Clock clock) {
		this.notifications = notifications;
		this.preferences = preferences;
		this.live = live;
		this.clock = clock;
	}

	/**
	 * One notification for each recipient who is active and has not switched the type off.
	 *
	 * @param recipients whom to tell what; somebody may be in several contents
	 * @param people     the recipients' accounts; whoever is missing is skipped
	 */
	void create(Map<Content, ? extends Collection<Long>> recipients, Map<Long, UserSummary> people) {
		Instant now = Instant.now(clock);
		List<Notification> created = new ArrayList<>();
		recipients.forEach((content, userIds) -> {
			Set<Long> muted = preferences.usersMuting(content.type(), userIds);
			String message = TaskNotificationService.truncate(content.message(), MAX_MESSAGE);
			for (Long id : userIds) {
				UserSummary user = people.get(id);
				if (user != null && user.active() && !muted.contains(id)) {
					created.add(new Notification(id, content.type(), content.title(), message, content.referenceType(),
							content.referenceId(), null, now));
				}
			}
		});
		if (!created.isEmpty()) {
			live.created(notifications.saveAll(created)); // one transaction: all recipients or none
		}
	}
}
