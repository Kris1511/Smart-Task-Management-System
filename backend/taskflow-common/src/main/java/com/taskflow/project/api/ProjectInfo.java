package com.taskflow.project.api;

import java.time.LocalDate;

/** What dashboards and reports need about a project. {@code status}: PLANNING, ACTIVE, ON_HOLD or COMPLETED. */
public record ProjectInfo(long id, String name, String status, LocalDate startDate, LocalDate endDate) {

	public boolean active() {
		return "ACTIVE".equals(status);
	}
}
