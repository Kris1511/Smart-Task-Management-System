package com.taskflow.notification.service;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;

import com.taskflow.auth.api.UserDirectory;
import com.taskflow.auth.api.UserSummary;
import com.taskflow.notification.api.TaskEventReceiver;
import com.taskflow.notification.entity.Notification;
import com.taskflow.notification.entity.NotificationType;
import com.taskflow.notification.service.NotificationCreator.Content;
import com.taskflow.task.api.TaskNotificationEvent;

/**
 * Turns task events into notifications. The task service sends an event only once the task change has committed, so a
 * rolled-back change never notifies anyone. People are never notified about their own actions; inactive users and
 * people who switched the type off are skipped.
 */
@Service
public class TaskNotificationService implements TaskEventReceiver {

	static final int MAX_TITLE_IN_MESSAGE = 120;
	static final int MAX_COMMENT_EXCERPT = 140;

	private final NotificationCreator creator;
	private final UserDirectory users;

	TaskNotificationService(NotificationCreator creator, UserDirectory users) {
		this.creator = creator;
		this.users = users;
	}

	/** Deliberately not one transaction: no database connection is held while the auth service is asked. */
	@Override
	public void receive(TaskNotificationEvent event) {
		Set<Long> mentioned = new LinkedHashSet<>(event.mentionedUserIds() == null ? List.of() : event.mentionedUserIds());
		Set<Long> others = recipients(event);
		others.removeAll(mentioned); // the mention says it all
		mentioned.remove(event.actorUserId());
		others.remove(event.actorUserId());
		if (mentioned.isEmpty() && others.isEmpty()) {
			return;
		}
		Set<Long> lookup = new HashSet<>(others);
		lookup.addAll(mentioned);
		lookup.add(event.actorUserId());
		Map<Long, UserSummary> people = users.findByIds(lookup);
		UserSummary actor = people.get(event.actorUserId());
		String actorName = actor != null ? actor.fullName() : "Someone";
		String task = quote(event.taskTitle());

		Map<Content, Set<Long>> recipients = new LinkedHashMap<>();
		if (!mentioned.isEmpty()) {
			recipients.put(about(event, NotificationType.TASK_MENTIONED, "You were mentioned",
					actorName + " mentioned you on " + task + ": " + quote(excerpt(event.newValue()))), mentioned);
		}
		if (!others.isEmpty()) {
			recipients.put(content(event, actorName, task), others);
		}
		creator.create(recipients, people);
	}

	/** Who hears of the event because of their part in the task. */
	private static Set<Long> recipients(TaskNotificationEvent event) {
		Set<Long> ids = new LinkedHashSet<>();
		switch (event.kind()) {
			case ASSIGNED, UPDATED, PRIORITY_CHANGED -> addIfPresent(ids, event.assigneeUserId());
			case UNASSIGNED -> addIfPresent(ids, event.previousAssigneeUserId());
			case STATUS_CHANGED, COMMENTED -> {
				addIfPresent(ids, event.assigneeUserId());
				ids.add(event.reporterUserId());
			}
			case MENTIONED -> {
				// Only the people who were added to the comment.
			}
		}
		return ids;
	}

	private static void addIfPresent(Set<Long> ids, Long id) {
		if (id != null) {
			ids.add(id);
		}
	}

	private static Content content(TaskNotificationEvent event, String actor, String task) {
		return switch (event.kind()) {
			case ASSIGNED -> about(event, NotificationType.TASK_ASSIGNED, "Task assigned to you",
					actor + " assigned you " + task + ".");
			case UNASSIGNED -> about(event, NotificationType.TASK_UNASSIGNED, "Task unassigned",
					actor + " removed you from " + task + ".");
			case STATUS_CHANGED -> about(event, NotificationType.TASK_STATUS_CHANGED, "Task status changed",
					actor + " moved " + task + " from " + label(event.oldValue()) + " to " + label(event.newValue()) + ".");
			case PRIORITY_CHANGED -> about(event, NotificationType.TASK_PRIORITY_CHANGED, "Task priority changed",
					actor + " changed the priority of " + task + " from " + label(event.oldValue()) + " to "
							+ label(event.newValue()) + ".");
			case UPDATED -> about(event, NotificationType.TASK_UPDATED, "Task updated",
					actor + " changed the " + joinChanges(event.changes()) + " of " + task + ".");
			case COMMENTED -> about(event, NotificationType.TASK_COMMENTED, "New comment",
					actor + " commented on " + task + ": " + quote(excerpt(event.newValue())));
			case MENTIONED -> throw new IllegalArgumentException("Has no recipients besides the people mentioned");
		};
	}

	private static Content about(TaskNotificationEvent event, NotificationType type, String title, String message) {
		return new Content(type, title, message, Notification.REFERENCE_TASK, event.taskId());
	}

	/** Name of a status or priority: "TODO" → "To do", "IN_PROGRESS" → "In progress". */
	static String label(String name) {
		if (name == null || name.isBlank()) {
			return "unknown";
		}
		if ("TODO".equals(name)) {
			return "To do";
		}
		String words = name.toLowerCase(Locale.ROOT).replace('_', ' ');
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

	static String quote(String text) {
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
