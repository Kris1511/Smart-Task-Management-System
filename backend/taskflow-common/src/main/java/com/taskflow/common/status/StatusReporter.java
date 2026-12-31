package com.taskflow.common.status;

import java.time.Duration;
import java.time.Instant;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.connection.RedisConnectionCommands;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.taskflow.common.events.OutgoingEvents;
import com.taskflow.common.events.OutgoingEvents.QueueStatus;
import com.taskflow.common.jobs.Jobs;
import com.taskflow.common.redis.RedisAccess;
import com.taskflow.common.status.ServiceStatus.Check;
import com.taskflow.common.status.ServiceStatus.Memory;

/** Looks at what this service depends on. */
@Component
public class StatusReporter {

	private static final Logger log = LoggerFactory.getLogger(StatusReporter.class);

	private final String service;
	private final Instant startedAt;
	private final JdbcTemplate jdbc;
	private final RedisAccess redis;
	private final Jobs jobs;
	private final ObjectProvider<OutgoingEvents> events;

	StatusReporter(ApplicationContext context, Environment environment, JdbcTemplate jdbc, RedisAccess redis, Jobs jobs,
			ObjectProvider<OutgoingEvents> events) {
		this.service = environment.getProperty("spring.application.name", "taskflow");
		this.startedAt = Instant.ofEpochMilli(context.getStartupDate());
		this.jdbc = jdbc;
		this.redis = redis;
		this.jobs = jobs;
		this.events = events;
	}

	public ServiceStatus report() {
		Check database = check(this::databaseAnswers);
		Check redisCheck = check(() -> redis.ask(r -> r.execute((RedisCallback<String>) RedisConnectionCommands::ping)) != null);
		Runtime runtime = Runtime.getRuntime();
		return new ServiceStatus(service, true, startedAt, database, redisCheck,
				new Memory((runtime.totalMemory() - runtime.freeMemory()) >> 20, runtime.maxMemory() >> 20),
				database.up() ? queue() : null, jobs.statuses());
	}

	private boolean databaseAnswers() {
		try {
			return Integer.valueOf(1).equals(jdbc.queryForObject("SELECT 1", Integer.class));
		} catch (DataAccessException e) {
			log.warn("The database does not answer: {}", e.getMostSpecificCause().toString());
			return false;
		}
	}

	private QueueStatus queue() {
		OutgoingEvents outgoing = events.getIfAvailable();
		return outgoing == null ? null : outgoing.status();
	}

	private static Check check(Supplier<Boolean> question) {
		long start = System.nanoTime();
		boolean up = question.get();
		return new Check(up, up ? Duration.ofNanos(System.nanoTime() - start).toMillis() : null);
	}
}
