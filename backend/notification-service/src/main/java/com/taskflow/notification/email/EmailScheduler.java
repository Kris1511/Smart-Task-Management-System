package com.taskflow.notification.email;

import java.time.Duration;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import com.taskflow.common.jobs.Jobs;

/** Sends waiting emails periodically. Off when {@code taskflow.mail.scheduled=false} (tests). */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "taskflow.mail.scheduled", havingValue = "true", matchIfMissing = true)
public class EmailScheduler {

	private final EmailSender sender;
	private final EmailSettings settings;
	private final Jobs jobs;

	EmailScheduler(EmailSender sender, EmailSettings settings, Jobs jobs) {
		this.sender = sender;
		this.settings = settings;
		this.jobs = jobs;
	}

	@Scheduled(initialDelayString = "${taskflow.mail.interval:15s}", fixedDelayString = "${taskflow.mail.interval:15s}")
	public void run() {
		if (settings.enabled()) {
			jobs.run("emails", EmailSender.WORK_TIME.plus(Duration.ofMinutes(2)), sender::sendDue);
		}
	}
}
