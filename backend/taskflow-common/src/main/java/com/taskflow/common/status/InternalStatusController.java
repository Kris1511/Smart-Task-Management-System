package com.taskflow.common.status;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** For the notification service, which shows administrators the state of all services. Guarded like every internal endpoint. */
@RestController
@PreAuthorize("hasRole('SERVICE')")
public class InternalStatusController {

	public static final String PATH = "/internal/status";

	private final StatusReporter reporter;

	InternalStatusController(StatusReporter reporter) {
		this.reporter = reporter;
	}

	@GetMapping(PATH)
	public ServiceStatus status() {
		return reporter.report();
	}
}
