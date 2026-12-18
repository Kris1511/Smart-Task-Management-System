package com.taskflow.dashboard.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import com.taskflow.dashboard.dto.DashboardDtos.PriorityCount;
import com.taskflow.dashboard.dto.DashboardDtos.StatusCount;
import com.taskflow.dashboard.dto.DashboardDtos.WorkloadRow;

/** GET /api/analytics and the project rows shared with reports. */
public final class AnalyticsDtos {

	private AnalyticsDtos() {
	}

	public enum Granularity {
		DAY, WEEK
	}

	public record AnalyticsSummary(Instant generatedAt, String timeZone, LocalDate from, LocalDate to,
			Granularity granularity, Totals totals, List<TrendPoint> trend, List<StatusCount> statusDistribution,
			List<PriorityCount> priorityDistribution, List<ProjectRow> projects, List<WorkloadRow> workload) {
	}

	/** {@code created}/{@code completed}: in the period. {@code open}/{@code overdue}: right now. */
	public record Totals(long created, long completed, long open, long overdue) {
	}

	/** One day, or seven days starting at {@code start} (the last bucket may be shorter); {@code end} is inclusive. */
	public record TrendPoint(LocalDate start, LocalDate end, long created, long completed) {
	}

	/**
	 * A project's tasks: {@code total}/{@code done}/{@code open}/{@code overdue} right now, {@code progress} =
	 * done ÷ total (null without tasks), {@code createdInPeriod}/{@code completedInPeriod} for the chosen dates.
	 */
	public record ProjectRow(long id, String name, String status, LocalDate startDate, LocalDate endDate, long total,
			long done, long open, long overdue, Double progress, long createdInPeriod, long completedInPeriod) {
	}
}
