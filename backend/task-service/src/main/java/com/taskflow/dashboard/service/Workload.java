package com.taskflow.dashboard.service;

import com.taskflow.dashboard.dto.DashboardDtos.WorkloadStatus;

/** The one workload rule, used by the dashboard, the team list and analytics. */
public final class Workload {

	private Workload() {
	}

	/** OVERLOADED: ≥ 10 open or ≥ 3 overdue · HIGH: ≥ 6 open or ≥ 1 overdue · BALANCED: ≥ 2 open · else LIGHT. */
	public static WorkloadStatus status(long open, long overdue) {
		if (open >= 10 || overdue >= 3) {
			return WorkloadStatus.OVERLOADED;
		}
		if (open >= 6 || overdue >= 1) {
			return WorkloadStatus.HIGH;
		}
		if (open >= 2) {
			return WorkloadStatus.BALANCED;
		}
		return WorkloadStatus.LIGHT;
	}
}
