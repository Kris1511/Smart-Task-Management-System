package com.taskflow.task.api;

import com.taskflow.common.internal.ServiceClient;

/** {@link TaskAssignments} over HTTP: asks the task service's {@value #UNASSIGN_PATH} endpoint. */
public class HttpTaskAssignments implements TaskAssignments {

	public static final String UNASSIGN_PATH = "/internal/tasks/unassign";

	private final ServiceClient tasks;

	public HttpTaskAssignments(ServiceClient tasks) {
		this.tasks = tasks;
	}

	@Override
	public void unassignOpenTasks(long projectId, long userId, long removedByUserId) {
		// Idempotent (a second call finds nothing left to unassign), so it may be repeated like a read.
		tasks.read(rest -> rest.post().uri(UNASSIGN_PATH)
				.body(new UnassignRequest(projectId, userId, removedByUserId)).retrieve().toBodilessEntity());
	}
}
