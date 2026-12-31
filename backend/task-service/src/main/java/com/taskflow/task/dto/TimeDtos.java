package com.taskflow.task.dto;

import java.time.Instant;
import java.util.List;

import com.taskflow.task.dto.TaskDtos.PersonRef;
import com.taskflow.task.dto.TaskDtos.ProjectSummary;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Time tracking: /api/tasks/{id}/time, /api/tasks/time and /api/tasks/timer. */
public final class TimeDtos {

	private TimeDtos() {
	}

	/** Entered or corrected by hand. */
	public record TimeEntryRequest(
			@Schema(example = "2027-01-29T08:00:00Z") @NotNull Instant startedAt,
			@Schema(example = "2027-01-29T09:30:00Z") @NotNull Instant endedAt,
			@Schema(example = "First draft") @Size(max = 255) String note) {
	}

	public record TimedTask(long id, String title, ProjectSummary project) {
	}

	/**
	 * @param task null if the task was deleted or the caller may no longer see it
	 * @param endedAt null while the timer is running, like {@code seconds}
	 * @param manual entered or corrected by hand
	 */
	public record TimeEntry(
			long id,
			TimedTask task,
			PersonRef person,
			Instant startedAt,
			Instant endedAt,
			Long seconds,
			boolean manual,
			String note,
			boolean canEdit,
			boolean canDelete) {
	}

	/**
	 * @param trackedSeconds finished time of everybody
	 * @param entries newest first: everybody's for the project's managers, otherwise the caller's own
	 * @param canTrack whether the caller may record time on this task
	 */
	public record TaskTime(Integer estimatedMinutes, long trackedSeconds, List<TimeEntry> entries, boolean canTrack) {
	}

	/** The caller's own entries that start in the period, newest first. {@code trackedSeconds} counts finished ones. */
	public record MyTime(Instant from, Instant to, long trackedSeconds, List<TimeEntry> entries) {
	}
}
