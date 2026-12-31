package com.taskflow.common.jobs;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntSupplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

import com.taskflow.common.error.Exceptions.ServiceUnavailableException;
import com.taskflow.common.web.CorrelationIdFilter;

/**
 * Runs the background jobs of a service: one instance at a time ({@link JobLock}), with an ID that connects the log lines of
 * a run in all services, and remembering how the last run went. A failure is logged and left to the next run.
 */
public class Jobs {

	private static final Logger log = LoggerFactory.getLogger(Jobs.class);

	private final JobLock lock;
	private final Clock clock;
	private final Map<String, JobStatus> statuses = new ConcurrentHashMap<>();

	/**
	 * How a job is doing in this instance.
	 *
	 * @param lastHandled how many things the last successful run dealt with
	 * @param failingSince null if the last run was successful
	 */
	public record JobStatus(String name, Instant lastRunAt, long lastMillis, int lastHandled, Instant failingSince) {
	}

	public Jobs(JobLock lock, Clock clock) {
		this.lock = lock;
		this.clock = clock;
	}

	/**
	 * Does the job, unless another instance is at it.
	 *
	 * @param atMost how long the job may take. After that another instance may start it
	 * @param work   returns how many things it dealt with. Must be safe to run twice, see {@link JobLock}
	 * @return false if another instance is at it
	 */
	public boolean run(String name, Duration atMost, IntSupplier work) {
		String owner = JobLock.newOwner();
		JobLock.Result result = lock.acquire(name, owner, atMost);
		if (result == JobLock.Result.HELD) {
			log.debug("Job {}: another instance is at it", name);
			return false;
		}
		String previousId = MDC.get(CorrelationIdFilter.MDC_KEY);
		MDC.put(CorrelationIdFilter.MDC_KEY, "job-" + UUID.randomUUID());
		try {
			perform(name, work);
		}
		finally {
			if (result == JobLock.Result.ACQUIRED && !lock.release(name, owner)) {
				log.warn("Job {} took longer than {} s, so another instance may have started it as well", name, atMost.toSeconds());
			}
			if (previousId == null) {
				MDC.remove(CorrelationIdFilter.MDC_KEY);
			} else {
				MDC.put(CorrelationIdFilter.MDC_KEY, previousId);
			}
		}
		return true;
	}

	private void perform(String name, IntSupplier work) {
		Instant start = Instant.now(clock);
		try {
			int handled = work.getAsInt();
			long millis = Duration.between(start, Instant.now(clock)).toMillis();
			log.debug("Job {} finished: {} in {} ms", name, handled, millis);
			statuses.put(name, new JobStatus(name, start, millis, handled, null));
		} catch (ServiceUnavailableException e) {
			log.warn("Job {} stopped: another service is unavailable. The next run tries again.", name);
			failed(name, start);
		} catch (RuntimeException e) {
			log.warn("Job {} failed", name, e);
			failed(name, start);
		}
	}

	private void failed(String name, Instant start) {
		long millis = Duration.between(start, Instant.now(clock)).toMillis();
		statuses.compute(name, (key, before) -> new JobStatus(name, start, millis, 0,
				before != null && before.failingSince() != null ? before.failingSince() : start));
	}

	/** The jobs that have run since this instance started. */
	public List<JobStatus> statuses() {
		Collection<JobStatus> all = statuses.values();
		return all.stream().sorted(Comparator.comparing(JobStatus::name)).toList();
	}
}
