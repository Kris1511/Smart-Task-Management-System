package com.taskflow.dashboard.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import com.taskflow.dashboard.dto.AnalyticsDtos.ProjectRow;
import com.taskflow.dashboard.dto.AnalyticsDtos.Totals;

/** /api/reports. */
public final class ReportDtos {

	private ReportDtos() {
	}

	public record ProjectReport(Instant generatedAt, String timeZone, LocalDate from, LocalDate to, Totals totals,
			List<ProjectRow> projects) {
	}

	/**
	 * Time recorded in the projects the caller manages: finished entries that start in the period.
	 *
	 * @param projects and {@code people}: most time first
	 * @param tasks the tasks with the most time in the period, at most 50
	 */
	public record TimeReport(Instant generatedAt, String timeZone, LocalDate from, LocalDate to, long trackedSeconds,
			List<ProjectTime> projects, List<PersonTime> people, List<TaskTimeRow> tasks) {
	}

	public record ProjectTime(long id, String name, long trackedSeconds, long people) {
	}

	public record PersonTime(long userId, String fullName, long trackedSeconds, long tasks) {
	}

	/** {@code totalSeconds}: all time ever, which is what the estimate is compared with. */
	public record TaskTimeRow(long id, String title, long projectId, String projectName, long trackedSeconds,
			Integer estimatedMinutes, long totalSeconds) {
	}

	/** What people finished in the projects the caller manages; {@code people}: most completed tasks first. */
	public record ProductivityReport(Instant generatedAt, String timeZone, LocalDate from, LocalDate to,
			ProductivityTotals totals, List<PersonProductivity> people) {
	}

	/** @param completedUnassigned completed tasks without an assignee; they count here but for nobody in the list */
	public record ProductivityTotals(long completed, long completedUnassigned, long onTime, long late, Double onTimeRate,
			Double averageCompletionDays, long trackedSeconds) {
	}

	/**
	 * A task counts for the person it is assigned to.
	 *
	 * @param onTime        completed by its due date; a completed task without one is neither {@code onTime} nor {@code late}
	 * @param openTasks     right now, like {@code overdueTasks}
	 */
	public record PersonProductivity(long userId, String fullName, String jobTitle, boolean active, long completed, long onTime,
			long late, Double onTimeRate, Double averageCompletionDays, long openTasks, long overdueTasks, long trackedSeconds) {
	}

	/** A CSV download. */
	public record CsvFile(String filename, byte[] content) {
	}
}
