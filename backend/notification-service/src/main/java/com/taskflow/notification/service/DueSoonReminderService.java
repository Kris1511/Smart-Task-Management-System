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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.taskflow.auth.api.UserDirectory;
import com.taskflow.auth.api.UserSummary;
import com.taskflow.notification.entity.Notification;
import com.taskflow.notification.entity.NotificationType;
import com.taskflow.notification.live.LiveUpdates;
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

	private final NotificationRepository notifications;
	private final DueTaskQuery tasks;
	private final UserDirectory users;
	private final NotificationPreferenceService preferences;
	private final TransactionTemplate transactions;
	private final LiveUpdates live;
	private final Clock clock;

	public DueSoonReminderService(NotificationRepository notifications, DueTaskQuery tasks, UserDirectory users,
			NotificationPreferenceService preferences, TransactionTemplate transactions, LiveUpdates live, Clock clock) {
		this.notifications = notifications;
		this.tasks = tasks;
		this.users = users;
		this.preferences = preferences;
		this.transactions = transactions;
		this.live = live;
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
		Set<Long> assigneeIds = due.stream().map(DueTask::assigneeUserId).collect(Collectors.toSet());
		Map<Long, UserSummary> assignees = users.findByIds(assigneeIds);
		Set<Long> muted = preferences.usersMuting(type, assigneeIds);
		int created = 0;
		for (DueTask task : due) {
			UserSummary assignee = assignees.get(task.assigneeUserId());
			if (assignee == null || !assignee.active() || muted.contains(task.assigneeUserId())) {
				continue;
			}
			String message = TaskNotificationService.quote(task.title()) + text;
			if (createOnce(new Notification(task.assigneeUserId(), type, title, message, Notification.REFERENCE_TASK,
					task.taskId(), dedupeKey(keyPrefix, task), now), dedupeKey(keyPrefix, task))) {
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

	private boolean createOnce(Notification notification, String key) {
		try {
			Boolean saved = transactions.execute(status -> {
				if (notifications.existsByDedupeKey(key)) {
					return false;
				}
				notifications.saveAndFlush(notification);
				return true;
			});
			if (!Boolean.TRUE.equals(saved)) {
				return false;
			}
			live.created(List.of(notification));
			return true;
		} catch (DataIntegrityViolationException e) {
			return false; // another instance created it first: the unique dedupe key did its job
		}
	}
}
