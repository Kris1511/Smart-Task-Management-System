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
			List<PriorityCount> priorityDistribution, List<ProjectRow> projects, List<WorkloadRow> workload,
			Performance performance) {
	}

	/**
	 * How the work of the period went.
	 *
	 * @param createdBefore         and {@code completedBefore}: in the period of the same length just before, to compare with
	 * @param averageCompletionDays from creation to completion, for the tasks completed in the period; null if there are none
	 * @param onTimeRate            {@code onTime ÷ (onTime + late)}, null if no completed task had a due date
	 */
	public record Performance(long createdBefore, long completedBefore, Double averageCompletionDays, long onTime, long late,
			Double onTimeRate, Effort effort) {
	}

	/**
	 * Estimated against recorded time, for completed tasks that have both.
	 *
	 * @param tasks        how many they are
	 * @param tasksLeftOut completed tasks without an estimate or without recorded time
	 */
	public record Effort(long tasks, long estimatedMinutes, long trackedSeconds, long tasksLeftOut) {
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
