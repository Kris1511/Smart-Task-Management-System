package com.taskflow.task.api;

import java.time.Instant;
import java.util.List;

import org.springframework.core.ParameterizedTypeReference;

import com.taskflow.common.internal.ServiceClient;

/** {@link DueTaskQuery} over HTTP: asks the task service's {@value #DUE_PATH} endpoint. */
public class HttpDueTaskQuery implements DueTaskQuery {

	public static final String DUE_PATH = "/internal/tasks/due";

	private static final ParameterizedTypeReference<List<DueTask>> TASKS = new ParameterizedTypeReference<>() {
	};

	private final ServiceClient tasks;

	public HttpDueTaskQuery(ServiceClient tasks) {
		this.tasks = tasks;
	}

	@Override
	public List<DueTask> dueBetween(Instant from, Instant to) {
		List<DueTask> due = tasks.read(rest -> rest.get()
				.uri(DUE_PATH + "?from={from}&to={to}", from, to)
				.retrieve().body(TASKS));
		if (due == null) {
			throw new IllegalStateException("The task service answered " + DUE_PATH + " without a body");
		}
		return due;
	}
}
