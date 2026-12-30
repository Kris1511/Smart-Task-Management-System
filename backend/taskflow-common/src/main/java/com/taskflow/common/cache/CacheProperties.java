package com.taskflow.common.cache;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.Assert;

/**
 * How long copies in Redis live ({@code taskflow.cache.*}). Changes to projects and tasks show at once anyway; this is
 * the limit for everything else, and for changes made while Redis was unavailable.
 */
@ConfigurationProperties("taskflow.cache")
public record CacheProperties(
		@DefaultValue("45s") Duration dashboardTtl,
		@DefaultValue("45s") Duration taskSummaryTtl,
		@DefaultValue("2m") Duration projectTtl) {

	static final Duration MAX_TTL = Duration.ofMinutes(5);

	public CacheProperties {
		check(dashboardTtl, "dashboard-ttl");
		check(taskSummaryTtl, "task-summary-ttl");
		check(projectTtl, "project-ttl");
	}

	private static void check(Duration ttl, String name) {
		Assert.isTrue(ttl.compareTo(Duration.ofSeconds(1)) >= 0 && ttl.compareTo(MAX_TTL) <= 0,
				() -> "taskflow.cache." + name + " must be between 1 second and 5 minutes");
	}
}
