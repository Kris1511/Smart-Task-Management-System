package com.taskflow.dashboard.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import com.taskflow.dashboard.dto.AnalyticsDtos.Effort;
import com.taskflow.dashboard.dto.AnalyticsDtos.TrendPoint;
import com.taskflow.dashboard.dto.DashboardDtos.WorkloadStatus;

/** GET /api/dashboard/insights. Field meanings are documented in docs/API_CONTRACTS.md. */
public final class InsightDtos {

	private InsightDtos() {
	}

	/**
	 * @param myTasks  the caller's own unfinished tasks that are due by the end of today, overdue ones included
	 * @param upcoming unfinished tasks due from now until the end of the sixth day after today
	 * @param overdue  all overdue tasks
	 * @param weeks    the last 8 weeks from Monday, the running one included
	 * @param months   the last 6 months, the running one included
	 * @param workload how many people have which workload; every status is present
	 */
	public record DashboardInsights(Instant generatedAt, String timeZone, TaskList myTasks, TaskList upcoming, TaskList overdue,
			List<TrendPoint> weeks, List<TrendPoint> months, List<WorkloadCount> workload, ProjectRisks risks,
			EffortComparison effort) {
	}

	/**
	 * @param total   how many there are
	 * @param overdue how many of them are overdue
	 * @param tasks   the first few, the earliest due date first
	 */
	public record TaskList(long total, long overdue, List<TaskItem> tasks) {
	}

	/** {@code assigneeName} is null for a task that nobody is assigned to. */
	public record TaskItem(long id, String title, long projectId, String projectName, Long assigneeUserId, String assigneeName,
			String status, String priority, Instant dueAt, boolean overdue) {
	}

	public record WorkloadCount(WorkloadStatus status, long people) {
	}

	/** The projects behind {@code kpis.atRiskProjects} of the summary; {@code projects} are the first few. */
	public record ProjectRisks(long total, List<ProjectRisk> projects) {
	}

	/** At risk because of {@code overdueTasks}, {@code endDatePassed} or both. */
	public record ProjectRisk(long id, String name, LocalDate endDate, boolean endDatePassed, long overdueTasks, long blockedTasks,
			long openTasks, Double progress) {
	}

	/** For the tasks completed in the last 30 days; {@code projects} are the first few, the largest estimate first. */
	public record EffortComparison(Effort total, List<ProjectEffort> projects) {
	}

	public record ProjectEffort(long id, String name, long tasks, long estimatedMinutes, long trackedSeconds) {
	}
}
