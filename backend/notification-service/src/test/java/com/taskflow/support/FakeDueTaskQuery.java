package com.taskflow.support;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.springframework.context.annotation.Primary;

import com.taskflow.common.error.Exceptions.ServiceUnavailableException;
import com.taskflow.task.api.DueTask;
import com.taskflow.task.api.DueTaskQuery;

/**
 * In-memory stand-in for the task service's due-task lookup, with the same contract. That finished, unassigned,
 * deleted and archived tasks are left out is the task service's job and is tested there, with the real client.
 */
@Primary
public class FakeDueTaskQuery implements DueTaskQuery {

	private final List<DueTask> tasks = new CopyOnWriteArrayList<>();
	private volatile boolean reachable = true;

	/** Adds the task, replacing an earlier version of it. */
	public void put(DueTask task) {
		tasks.removeIf(t -> t.taskId() == task.taskId());
		tasks.add(task);
	}

	/** {@code false} = behave as if the task service were down. Reset it in a {@code finally}. */
	public void setReachable(boolean reachable) {
		this.reachable = reachable;
	}

	@Override
	public List<DueTask> dueBetween(Instant from, Instant to) {
		if (!reachable) {
			throw new ServiceUnavailableException();
		}
		return tasks.stream()
				.filter(t -> !t.dueAt().isBefore(from) && t.dueAt().isBefore(to))
				.sorted(Comparator.comparing(DueTask::dueAt))
				.toList();
	}
}
