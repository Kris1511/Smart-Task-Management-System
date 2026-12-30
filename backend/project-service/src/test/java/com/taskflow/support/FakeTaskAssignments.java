package com.taskflow.support;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.springframework.context.annotation.Primary;

import com.taskflow.common.error.Exceptions.ServiceUnavailableException;
import com.taskflow.task.api.TaskAssignments;
import com.taskflow.task.api.UnassignRequest;

/**
 * Stands in for the task service and records what it was asked. The real client is tested against the real endpoint
 * in the task service.
 */
@Primary
public class FakeTaskAssignments implements TaskAssignments {

	private final List<UnassignRequest> requests = new CopyOnWriteArrayList<>();
	private volatile boolean reachable = true;

	@Override
	public void unassignOpenTasks(long projectId, long userId, long removedByUserId) {
		if (!reachable) {
			throw new ServiceUnavailableException();
		}
		requests.add(new UnassignRequest(projectId, userId, removedByUserId));
	}

	/** {@code false} = behave as if the task service were down. Reset it in a {@code finally}. */
	public void setReachable(boolean reachable) {
		this.reachable = reachable;
	}

	public List<UnassignRequest> requestsFor(long projectId) {
		return requests.stream().filter(r -> r.projectId() == projectId).toList();
	}
}
