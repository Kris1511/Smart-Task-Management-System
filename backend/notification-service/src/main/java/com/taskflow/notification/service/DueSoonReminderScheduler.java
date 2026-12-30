package com.taskflow.notification.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import com.taskflow.common.error.Exceptions.ServiceUnavailableException;

/** Runs the due-soon and overdue checks periodically. Off when {@code taskflow.notifications.due-soon.enabled=false} (tests). */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "taskflow.notifications.due-soon.enabled", havingValue = "true", matchIfMissing = true)
public class DueSoonReminderScheduler {

	private static final Logger log = LoggerFactory.getLogger(DueSoonReminderScheduler.class);

	private final DueSoonReminderService reminders;

	public DueSoonReminderScheduler(DueSoonReminderService reminders) {
		this.reminders = reminders;
	}

	@Scheduled(initialDelayString = "${taskflow.notifications.due-soon.initial-delay:1m}",
			fixedDelayString = "${taskflow.notifications.due-soon.interval:15m}")
	public void run() {
		try {
			reminders.sendDueSoonReminders();
			reminders.sendOverdueNotices();
		} catch (ServiceUnavailableException e) {
			log.warn("Due-soon and overdue notifications skipped: the task or auth service is unavailable. The next run tries again.");
		} catch (RuntimeException e) {
			log.warn("Due-soon and overdue run failed", e);
		}
	}
}
