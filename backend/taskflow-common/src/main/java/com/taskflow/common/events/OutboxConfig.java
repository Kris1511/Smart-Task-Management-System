package com.taskflow.common.events;

import java.time.Clock;

import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

import tools.jackson.databind.json.JsonMapper;

import com.taskflow.common.audit.AuditTrail;
import com.taskflow.common.internal.ServiceClients;
import com.taskflow.common.jobs.Jobs;

/** Active in the services that have a table {@code outgoing_events} ({@code taskflow.outbox.enabled=true}). */
@Configuration(proxyBeanMethods = false)
@ConditionalOnBooleanProperty("taskflow.outbox.enabled")
@EnableConfigurationProperties(OutboxProperties.class)
public class OutboxConfig {

	@Bean
	OutgoingEvents outgoingEvents(JdbcTemplate jdbc, JsonMapper json, Clock clock) {
		return new OutgoingEvents(jdbc, json, clock);
	}

	@Bean
	EventDelivery eventDelivery(ServiceClients clients) {
		return new HttpEventDelivery(clients.forService("notification"));
	}

	@Bean
	EventDispatcher eventDispatcher(OutgoingEvents events, EventDelivery delivery, Jobs jobs, OutboxProperties settings,
			Clock clock) {
		return new EventDispatcher(events, delivery, jobs, settings, clock);
	}

	@Bean
	AuditTrail auditTrail(ApplicationEventPublisher publisher, Clock clock) {
		return new AuditTrail(publisher, clock);
	}
}
