package com.taskflow.notification.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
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
import com.taskflow.notification.repository.NotificationRepository;
import com.taskflow.project.api.ProjectDirectory;
import com.taskflow.task.api.DueTask;
import com.taskflow.task.api.TaskStatistics;

/**
 * Tells assignees when an unfinished task in a live project is due within the next 24 hours. Each task gets at most one
 * reminder per due time (the dedupe key includes it), so moving the due date later produces a new one.
 */
@Service
public class DueSoonReminderService {

	private static final Logger log = LoggerFactory.getLogger(DueSoonReminderService.class);

	static final Duration WINDOW = Duration.ofHours(24);

	private final NotificationRepository notifications;
	private final TaskStatistics tasks;
	private final ProjectDirectory projects;
	private final UserDirectory users;
	private final NotificationPreferenceService preferences;
	private final TransactionTemplate transactions;
	private final Clock clock;

	public DueSoonReminderService(NotificationRepository notifications, TaskStatistics tasks, ProjectDirectory projects,
			UserDirectory users, NotificationPreferenceService preferences, TransactionTemplate transactions, Clock clock) {
		this.notifications = notifications;
		this.tasks = tasks;
		this.projects = projects;
		this.users = users;
		this.preferences = preferences;
		this.transactions = transactions;
		this.clock = clock;
	}

	/** Creates the reminders that are due now; returns how many were created. */
	public int sendDueSoonReminders() {
		Instant now = Instant.now(clock);
		var due = tasks.openAssignedTasksDueBetween(now, now.plus(WINDOW));
		if (due.isEmpty()) {
			return 0;
		}
		// Archived projects are read-only, so their tasks need no reminders.
		Set<Long> live = projects.liveProjectIds(due.stream().map(DueTask::projectId).collect(Collectors.toSet()));
		Set<Long> assigneeIds = due.stream().map(DueTask::assigneeUserId).collect(Collectors.toSet());
		Map<Long, UserSummary> assignees = users.findByIds(assigneeIds);
		Set<Long> muted = preferences.usersMuting(NotificationType.TASK_DUE_SOON, assigneeIds);
		int created = 0;
		for (DueTask task : due) {
			if (!live.contains(task.projectId())) {
				continue;
			}
			UserSummary assignee = assignees.get(task.assigneeUserId());
			if (assignee == null || !assignee.active() || muted.contains(task.assigneeUserId())) {
				continue;
			}
			if (createOnce(task, now)) {
				created++;
			}
		}
		if (created > 0) {
			log.info("Created {} due-soon reminder(s)", created);
		}
		return created;
	}

	static String dedupeKey(DueTask task) {
		return "due:" + task.taskId() + ":" + task.dueAt().getEpochSecond();
	}

	private boolean createOnce(DueTask task, Instant now) {
		String key = dedupeKey(task);
		try {
			Boolean saved = transactions.execute(status -> {
				if (notifications.existsByDedupeKey(key)) {
					return false;
				}
				String title = TaskNotificationListener.truncate(task.title(), TaskNotificationListener.MAX_TITLE_IN_MESSAGE);
				notifications.saveAndFlush(new Notification(task.assigneeUserId(), NotificationType.TASK_DUE_SOON,
						"Task due soon", "“" + title + "” is due within 24 hours.", Notification.REFERENCE_TASK,
						task.taskId(), key, now));
				return true;
			});
			return Boolean.TRUE.equals(saved);
		} catch (DataIntegrityViolationException e) {
			return false; // another instance created it first: the unique dedupe key did its job
		}
	}
}
