package com.taskflow.task.service;

import java.time.Duration;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import com.taskflow.common.jobs.Jobs;

/** Creates recurring tasks when they are due. Off when {@code taskflow.recurring-tasks.enabled=false} (tests). */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "taskflow.recurring-tasks.enabled", havingValue = "true", matchIfMissing = true)
public class RecurringTaskScheduler {

	private final RecurringTaskGenerator generator;
	private final Jobs jobs;

	RecurringTaskScheduler(RecurringTaskGenerator generator, Jobs jobs) {
		this.generator = generator;
		this.jobs = jobs;
	}

	@Scheduled(initialDelayString = "${taskflow.recurring-tasks.initial-delay:30s}",
			fixedDelayString = "${taskflow.recurring-tasks.interval:1m}")
	public void run() {
		jobs.run("recurring-tasks", Duration.ofMinutes(5), generator::createDueTasks);
	}
}
