package com.taskflow.common.status;

import java.time.Instant;
import java.util.List;

import com.taskflow.common.events.OutgoingEvents.QueueStatus;
import com.taskflow.common.jobs.Jobs.JobStatus;

/**
 * How one instance of a service is doing.
 *
 * @param available      false if the service did not answer; everything else is null then
 * @param outgoingEvents null if the service has none, or if its database does not answer
 */
public record ServiceStatus(String service, boolean available, Instant startedAt, Check database, Check redis, Memory memory,
		QueueStatus outgoingEvents, List<JobStatus> jobs) {

	/** @param millis how long the answer took; null without one */
	public record Check(boolean up, Long millis) {
	}

	/** The memory for the program's data, in MB. */
	public record Memory(long usedMb, long maxMb) {
	}

	public static ServiceStatus unavailable(String service) {
		return new ServiceStatus(service, false, null, null, null, null, null, null);
	}
}
