package com.taskflow.notification.service;

import java.time.Duration;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import com.taskflow.common.jobs.Jobs;

/** Runs the due-soon and overdue checks periodically. Off when {@code taskflow.notifications.due-soon.enabled=false} (tests). */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "taskflow.notifications.due-soon.enabled", havingValue = "true", matchIfMissing = true)
public class DueSoonReminderScheduler {

	private static final Duration AT_MOST = Duration.ofMinutes(5);

	private final DueSoonReminderService reminders;
	private final Jobs jobs;

	public DueSoonReminderScheduler(DueSoonReminderService reminders, Jobs jobs) {
		this.reminders = reminders;
		this.jobs = jobs;
	}

	@Scheduled(initialDelayString = "${taskflow.notifications.due-soon.initial-delay:1m}",
			fixedDelayString = "${taskflow.notifications.due-soon.interval:15m}")
	public void run() {
		jobs.run("due-soon", AT_MOST, reminders::sendDueSoonReminders);
		jobs.run("overdue", AT_MOST, reminders::sendOverdueNotices);
	}
}
