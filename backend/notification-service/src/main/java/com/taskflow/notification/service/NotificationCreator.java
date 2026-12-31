package com.taskflow.notification.service;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import com.taskflow.auth.api.UserSummary;
import com.taskflow.common.Texts;
import com.taskflow.notification.email.EmailQueue;
import com.taskflow.notification.entity.Notification;
import com.taskflow.notification.entity.NotificationType;
import com.taskflow.notification.live.LiveUpdates;
import com.taskflow.notification.repository.NotificationRepository;

/** Stores notifications with their emails and shows them at once to the recipients who have the web app open. */
@Component
class NotificationCreator {

	static final int MAX_MESSAGE = 500;

	private static final Logger log = LoggerFactory.getLogger(NotificationCreator.class);

	private final NotificationRepository notifications;
	private final NotificationPreferenceService preferences;
	private final EmailQueue emails;
	private final LiveUpdates live;
	private final TransactionTemplate transactions;
	private final Clock clock;

	/** What the notification says and what it opens; {@code referenceType} and {@code referenceId} may be null. */
	record Content(NotificationType type, String title, String message, String referenceType, Long referenceId) {
	}

	NotificationCreator(NotificationRepository notifications, NotificationPreferenceService preferences, EmailQueue emails,
			LiveUpdates live, TransactionTemplate transactions, Clock clock) {
		this.notifications = notifications;
		this.preferences = preferences;
		this.emails = emails;
		this.live = live;
		this.transactions = transactions;
		this.clock = clock;
	}

	/**
	 * One notification for each recipient who is active and has not switched the type off. Does nothing if the event arrived
	 * before: its sender repeats it until it hears from us.
	 *
	 * @param recipients whom to tell what; nobody may be in several contents
	 * @param people     the recipients' accounts; whoever is missing is skipped
	 */
	void createForEvent(UUID eventId, Map<Content, ? extends Collection<Long>> recipients, Map<Long, UserSummary> people) {
		Instant now = Instant.now(clock);
		List<Notification> created = new ArrayList<>();
		recipients.forEach((content, userIds) -> {
			Set<Long> muted = preferences.usersMuting(content.type(), userIds);
			String message = Texts.shorten(content.message(), MAX_MESSAGE);
			for (Long id : userIds) {
				UserSummary user = people.get(id);
				if (user != null && user.active() && !muted.contains(id)) {
					created.add(new Notification(id, content.type(), content.title(), message, content.referenceType(),
							content.referenceId(), "event:" + eventId + ":" + id, now));
				}
			}
		});
		if (!created.isEmpty() && !storeOnce(created)) {
			log.info("Event {} arrived again and was ignored", eventId);
		}
	}

	/**
	 * Stores the notifications and their emails in one transaction.
	 *
	 * @param created each with a dedupe key
	 * @return false if one of them exists already; then none is stored
	 */
	boolean storeOnce(List<Notification> created) {
		List<String> keys = created.stream().map(Notification::getDedupeKey).toList();
		try {
			boolean stored = transactions.execute(status -> {
				if (notifications.existsByDedupeKeyIn(keys)) {
					return false;
				}
				emails.add(notifications.saveAllAndFlush(created));
				return true;
			});
			if (!stored) {
				return false;
			}
		} catch (DataIntegrityViolationException e) {
			if (notifications.existsByDedupeKeyIn(keys)) {
				return false; // another instance was faster: the unique key did its job
			}
			throw e;
		}
		live.created(created);
		return true;
	}
}
