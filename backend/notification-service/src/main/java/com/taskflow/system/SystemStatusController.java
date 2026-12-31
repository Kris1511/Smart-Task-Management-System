package com.taskflow.system;

import java.time.Instant;
import java.util.List;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.taskflow.common.status.ServiceStatus;
import com.taskflow.notification.email.EmailQueue.EmailStatus;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

/** /api/system — for administrators: how the services are doing. */
@Tag(name = "Administration")
@RestController
@PreAuthorize("hasRole('ADMIN')")
public class SystemStatusController {

	private final SystemStatusService status;

	/** @param liveConnections open connections of people who are signed in, in the instance that answered */
	public record SystemStatus(Instant checkedAt, List<ServiceStatus> services, EmailStatus email, int liveConnections) {
	}

	public SystemStatusController(SystemStatusService status) {
		this.status = status;
	}

	@Operation(summary = "How the services are doing")
	@GetMapping("/api/system/status")
	public SystemStatus status() {
		return status.check();
	}
}
