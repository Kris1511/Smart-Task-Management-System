package com.taskflow.common.events;

import java.time.Duration;
import java.util.stream.Stream;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.Assert;

/**
 * How {@link OutgoingEvents} are sent ({@code taskflow.outbox.*}).
 *
 * @param pollInterval  how often to look for events nobody sent, for example because an instance died. Normally an event
 *                      leaves right after its change
 * @param retryDelay    wait after the first failure; doubled with every further one
 * @param maxRetryDelay the longest wait
 * @param giveUpAfter   when an event is no longer sent. It stays in the table, marked as failed
 */
@ConfigurationProperties("taskflow.outbox")
public record OutboxProperties(
		@DefaultValue("1m") Duration pollInterval,
		@DefaultValue("5s") Duration retryDelay,
		@DefaultValue("2m") Duration maxRetryDelay,
		@DefaultValue("3d") Duration giveUpAfter) {

	public OutboxProperties {
		Assert.isTrue(Stream.of(pollInterval, retryDelay, giveUpAfter).allMatch(d -> d.compareTo(Duration.ZERO) > 0)
				&& maxRetryDelay.compareTo(retryDelay) >= 0,
				"taskflow.outbox: the times must be positive, max-retry-delay at least retry-delay");
	}

	Duration delayAfter(int failures) {
		Duration delay = retryDelay;
		for (int i = 1; i < failures && delay.compareTo(maxRetryDelay) < 0; i++) {
			delay = delay.multipliedBy(2);
		}
		return delay.compareTo(maxRetryDelay) < 0 ? delay : maxRetryDelay;
	}
}
