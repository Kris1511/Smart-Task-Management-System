package com.taskflow.common.limit;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.Assert;

/**
 * How often one caller may use the API ({@code taskflow.rate-limit.*}).
 *
 * @param rules by name; a request counts for every rule it matches
 */
@ConfigurationProperties("taskflow.rate-limit")
public record RateLimitProperties(@DefaultValue("true") boolean enabled, @DefaultValue Map<String, Rule> rules) {

	/**
	 * @param methods HTTP methods; empty = all
	 * @param paths   patterns such as {@code /api/tasks/{id}/attachments/**}
	 * @param limit   requests per period and caller; 0 = no limit
	 */
	public record Rule(@DefaultValue List<String> methods, List<String> paths, int limit, @DefaultValue("1m") Duration period) {

		public Rule {
			Assert.isTrue(paths != null && !paths.isEmpty(), "taskflow.rate-limit.rules.*.paths must not be empty");
			Assert.isTrue(limit >= 0, "taskflow.rate-limit.rules.*.limit must not be negative");
			Assert.isTrue(period.compareTo(Duration.ofSeconds(1)) >= 0 && period.compareTo(Duration.ofDays(1)) <= 0,
					"taskflow.rate-limit.rules.*.period must be between 1 second and 1 day");
		}
	}

	public RateLimitProperties {
		rules = Map.copyOf(rules);
	}
}
