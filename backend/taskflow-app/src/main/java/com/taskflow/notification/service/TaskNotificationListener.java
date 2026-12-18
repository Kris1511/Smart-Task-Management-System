package com.taskflow.notification.service;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.taskflow.auth.api.UserDirectory;
import com.taskflow.auth.api.UserSummary;
import com.taskflow.notification.entity.Notification;
import com.taskflow.notification.entity.NotificationType;
import com.taskflow.notification.repository.NotificationRepository;
import com.taskflow.task.api.TaskNotificationEvent;

/**
 * Turns task events into notifications once the task change has committed (so a rolled-back change
 * never notifies anyone). People are never notified about their own actions; inactive users and people who
 * switched the type off are skipped. A failure here is logged and does not affect the task change, which has already succeeded.
 */
@Component
public class TaskNotificationListener {

	private static final Logger log = LoggerFactory.getLogger(TaskNotificationListener.class);

	static final int MAX_MESSAGE = 500;
	static final int MAX_TITLE_IN_MESSAGE = 120;
	static final int MAX_COMMENT_EXCERPT = 140;

	private final NotificationRepository notifications;
	private final NotificationPreferenceService preferences;
	private final UserDirectory users;
	private final Clock clock;

	public TaskNotificationListener(NotificationRepository notifications, NotificationPreferenceService preferences,
			UserDirectory users, Clock clock) {
		this.notifications = notifications;
		this.preferences = preferences;
		this.users = users;
		this.clock = clock;
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public void on(TaskNotificationEvent event) {
		try {
			deliver(event);
		} catch (RuntimeException e) {
			log.warn("Could not create {} notifications for task {}", event.kind(), event.taskId(), e);
		}
	}

	void deliver(TaskNotificationEvent event) {
		Set<Long> recipients = recipients(event);
		recipients.remove(event.actorUserId());
		if (recipients.isEmpty()) {
			return;
		}
		Set<Long> lookup = new LinkedHashSet<>(recipients);
		lookup.add(event.actorUserId());
		Map<Long, UserSummary> people = users.findByIds(lookup);
		UserSummary actor = people.get(event.actorUserId());
		String actorName = actor != null ? actor.fullName() : "Someone";
		String task = quote(event.taskTitle());
		Instant now = Instant.now(clock);
		Content content = content(event, actorName, task);
		Set<Long> muted = preferences.usersMuting(content.type(), recipients);

		for (long recipient : recipients) {
			UserSummary person = people.get(recipient);
			if (person == null || !person.active() || muted.contains(recipient)) {
				continue;
			}
			notifications.save(new Notification(recipient, content.type(), content.title(),
					truncate(content.message(), MAX_MESSAGE), Notification.REFERENCE_TASK, event.taskId(), null, now));
		}
	}

	private static Set<Long> recipients(TaskNotificationEvent event) {
		Set<Long> ids = new LinkedHashSet<>();
		switch (event.kind()) {
			case ASSIGNED, UPDATED -> addIfPresent(ids, event.assigneeUserId());
			case UNASSIGNED -> addIfPresent(ids, event.previousAssigneeUserId());
			case STATUS_CHANGED, COMMENTED -> {
				addIfPresent(ids, event.assigneeUserId());
				ids.add(event.reporterUserId());
			}
		}
		return ids;
	}

	private static void addIfPresent(Set<Long> ids, Long id) {
		if (id != null) {
			ids.add(id);
		}
	}

	private record Content(NotificationType type, String title, String message) {
	}

	private static Content content(TaskNotificationEvent event, String actor, String task) {
		return switch (event.kind()) {
			case ASSIGNED -> new Content(NotificationType.TASK_ASSIGNED, "Task assigned to you",
					actor + " assigned you " + task + ".");
			case UNASSIGNED -> new Content(NotificationType.TASK_UNASSIGNED, "Task unassigned",
					actor + " removed you from " + task + ".");
			case STATUS_CHANGED -> new Content(NotificationType.TASK_STATUS_CHANGED, "Task status changed",
					actor + " moved " + task + " from " + statusLabel(event.oldValue()) + " to "
							+ statusLabel(event.newValue()) + ".");
			case UPDATED -> new Content(NotificationType.TASK_UPDATED, "Task updated",
					actor + " changed the " + joinChanges(event.changes()) + " of " + task + ".");
			case COMMENTED -> new Content(NotificationType.TASK_COMMENTED, "New comment",
					actor + " commented on " + task + ": " + quote(excerpt(event.newValue())));
		};
	}

	/** "TODO" → "To do", "IN_PROGRESS" → "In progress". */
	static String statusLabel(String status) {
		if (status == null || status.isBlank()) {
			return "unknown";
		}
		if ("TODO".equals(status)) {
			return "To do";
		}
		String words = status.toLowerCase(Locale.ROOT).replace('_', ' ');
		return Character.toUpperCase(words.charAt(0)) + words.substring(1);
	}

	static String joinChanges(List<String> changes) {
		if (changes == null || changes.isEmpty()) {
			return "details";
		}
		if (changes.size() == 1) {
			return changes.get(0);
		}
		return String.join(", ", changes.subList(0, changes.size() - 1)) + " and " + changes.get(changes.size() - 1);
	}

	private static String quote(String text) {
		return "“" + truncate(text == null ? "" : text, MAX_TITLE_IN_MESSAGE) + "”";
	}

	private static String excerpt(String text) {
		String oneLine = text == null ? "" : text.strip().replaceAll("\\s+", " ");
		return truncate(oneLine, MAX_COMMENT_EXCERPT);
	}

	static String truncate(String text, int max) {
		if (text.length() <= max) {
			return text;
		}
		int end = max - 1;
		if (Character.isHighSurrogate(text.charAt(end - 1))) {
			end--; // never split a surrogate pair (emoji)
		}
		return text.substring(0, end).stripTrailing() + "…";
	}
}
