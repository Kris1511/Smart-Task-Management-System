package com.taskflow.notification.live;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Live connections ({@code taskflow.notifications.live.*}).
 *
 * @param signInTimeout how long a connection may stay open without a valid access token
 * @param pingInterval  how often every connection gets a message; shorter than the 60 seconds after which Nginx closes a
 *                      silent one
 * @param checkInterval how often connections without a valid token are looked for
 * @param maxConnections for the whole service
 * @param maxPerUser     tabs and devices of one person
 */
@ConfigurationProperties("taskflow.notifications.live")
public record LiveProperties(
		@DefaultValue("10s") Duration signInTimeout,
		@DefaultValue("25s") Duration pingInterval,
		@DefaultValue("5s") Duration checkInterval,
		@DefaultValue("2000") int maxConnections,
		@DefaultValue("10") int maxPerUser) {
}
