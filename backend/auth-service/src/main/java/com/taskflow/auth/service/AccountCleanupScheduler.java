package com.taskflow.auth.service;

import java.time.Duration;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import com.taskflow.common.jobs.Jobs;

/** Runs {@link AccountCleanup} periodically. Off when {@code taskflow.security.cleanup.enabled=false} (tests). */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "taskflow.security.cleanup.enabled", havingValue = "true", matchIfMissing = true)
public class AccountCleanupScheduler {

	private final AccountCleanup cleanup;
	private final Jobs jobs;

	public AccountCleanupScheduler(AccountCleanup cleanup, Jobs jobs) {
		this.cleanup = cleanup;
		this.jobs = jobs;
	}

	@Scheduled(initialDelayString = "${taskflow.security.cleanup.initial-delay:2m}",
			fixedDelayString = "${taskflow.security.cleanup.interval:6h}")
	public void run() {
		jobs.run("account-cleanup", Duration.ofMinutes(5), cleanup::run);
	}
}
