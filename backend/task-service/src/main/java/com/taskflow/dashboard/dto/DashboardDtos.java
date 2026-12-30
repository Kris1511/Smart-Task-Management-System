package com.taskflow.dashboard.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** GET /api/dashboard/summary. Field meanings are documented in docs/API_CONTRACTS.md. */
public final class DashboardDtos {

	private DashboardDtos() {
	}

	public enum WorkloadStatus {
		LIGHT, BALANCED, HIGH, OVERLOADED
	}

	public record DashboardSummary(Instant generatedAt, String timeZone, Kpis kpis, long overdueTasks,
			List<StatusCount> statusDistribution, List<PriorityCount> priorityDistribution, TeamActivity teamActivity,
			List<WorkloadRow> teamWorkload) {
	}

	/** {@code utilizationRate} (0–1) and {@code averageCompletionDays} are null when they cannot be calculated. */
	public record Kpis(long activeProjects, Double utilizationRate, Double averageCompletionDays, long atRiskProjects) {
	}

	public record StatusCount(String status, long count) {
	}

	public record PriorityCount(String priority, long count) {
	}

	/** Only non-empty cells are listed. {@code changeVsPreviousPeriod} is a ratio, null when the previous period had none. */
	public record TeamActivity(LocalDate from, LocalDate to, long totalEvents, Double changeVsPreviousPeriod,
			List<ActivityCell> cells) {
	}

	public record ActivityCell(LocalDate date, int hour, long count) {
	}

	public record WorkloadRow(long userId, String fullName, String jobTitle, boolean active, long activeTasks,
			long overdueTasks, WorkloadStatus status) {
	}
}
