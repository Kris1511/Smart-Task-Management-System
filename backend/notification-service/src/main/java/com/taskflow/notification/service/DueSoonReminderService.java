package com.taskflow.notification.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.taskflow.auth.api.UserDirectory;
import com.taskflow.auth.api.UserSummary;
import com.taskflow.notification.entity.Notification;
import com.taskflow.notification.entity.NotificationType;
import com.taskflow.notification.repository.NotificationRepository;
import com.taskflow.task.api.DueTask;
import com.taskflow.task.api.DueTaskQuery;

/**
 * Tells assignees when an unfinished task in a live project is due within the next 24 hours, and again when it is
 * overdue. Each happens at most once per task and due time (the dedupe key includes both), so moving the due date later
 * produces new ones.
 */
@Service
public class DueSoonReminderService {

	private static final Logger log = LoggerFactory.getLogger(DueSoonReminderService.class);

	static final Duration WINDOW = Duration.ofHours(24);

	/** Tasks that became overdue longer ago get no notice, so a first start or a long interruption does not send a flood. */
	static final Duration OVERDUE_WINDOW = Duration.ofDays(3);

	private final NotificationCreator creator;
	private final NotificationRepository notifications;
	private final DueTaskQuery tasks;
	private final UserDirectory users;
	private final NotificationPreferenceService preferences;
	private final Clock clock;

	DueSoonReminderService(NotificationCreator creator, NotificationRepository notifications, DueTaskQuery tasks,
			UserDirectory users, NotificationPreferenceService preferences, Clock clock) {
		this.creator = creator;
		this.notifications = notifications;
		this.tasks = tasks;
		this.users = users;
		this.preferences = preferences;
		this.clock = clock;
	}

	/** Creates the reminders that are due now; returns how many were created. */
	public int sendDueSoonReminders() {
		Instant now = Instant.now(clock);
		return createFor(tasks.dueBetween(now, now.plus(WINDOW)), NotificationType.TASK_DUE_SOON, "due", "Task due soon",
				" is due within 24 hours.", now);
	}

	/** Creates the notices for tasks that have become overdue; returns how many were created. */
	public int sendOverdueNotices() {
		Instant now = Instant.now(clock);
		return createFor(tasks.dueBetween(now.minus(OVERDUE_WINDOW), now), NotificationType.TASK_OVERDUE, "overdue", "Task overdue",
				" is overdue.", now);
	}

	private int createFor(List<DueTask> due, NotificationType type, String keyPrefix, String title, String text, Instant now) {
		if (due.isEmpty()) {
			return 0;
		}
		// Every run finds the same tasks again until they are done; most have been dealt with.
		Set<String> told = notifications.findDedupeKeys(due.stream().map(task -> dedupeKey(keyPrefix, task)).toList());
		List<DueTask> open = due.stream().filter(task -> !told.contains(dedupeKey(keyPrefix, task))).toList();
		if (open.isEmpty()) {
			return 0;
		}
		Set<Long> assigneeIds = open.stream().map(DueTask::assigneeUserId).collect(Collectors.toSet());
		Map<Long, UserSummary> assignees = users.findByIds(assigneeIds);
		Set<Long> muted = preferences.usersMuting(type, assigneeIds);
		int created = 0;
		for (DueTask task : open) {
			UserSummary assignee = assignees.get(task.assigneeUserId());
			if (assignee == null || !assignee.active() || muted.contains(task.assigneeUserId())) {
				continue;
			}
			String message = TaskNotificationService.quote(task.title()) + text;
			if (creator.storeOnce(List.of(new Notification(task.assigneeUserId(), type, title, message, Notification.REFERENCE_TASK,
					task.taskId(), dedupeKey(keyPrefix, task), now)))) {
				created++;
			}
		}
		if (created > 0) {
			log.info("Created {} {} notification(s)", created, type);
		}
		return created;
	}

	private static String dedupeKey(String prefix, DueTask task) {
		return prefix + ":" + task.taskId() + ":" + task.dueAt().getEpochSecond();
	}
}
