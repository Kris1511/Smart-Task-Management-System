package com.taskflow.task.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import com.taskflow.common.error.Exceptions.ServiceUnavailableException;

/** Creates recurring tasks when they are due. Off when {@code taskflow.recurring-tasks.enabled=false} (tests). */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "taskflow.recurring-tasks.enabled", havingValue = "true", matchIfMissing = true)
public class RecurringTaskScheduler {

	private static final Logger log = LoggerFactory.getLogger(RecurringTaskScheduler.class);

	private final RecurringTaskGenerator generator;

	RecurringTaskScheduler(RecurringTaskGenerator generator) {
		this.generator = generator;
	}

	@Scheduled(initialDelayString = "${taskflow.recurring-tasks.initial-delay:30s}",
			fixedDelayString = "${taskflow.recurring-tasks.interval:1m}")
	public void run() {
		try {
			generator.createDueTasks();
		} catch (ServiceUnavailableException e) {
			log.warn("Recurring tasks skipped: the project or auth service is unavailable. The next run tries again.");
		} catch (RuntimeException e) {
			log.warn("Creating recurring tasks failed", e);
		}
	}
}
