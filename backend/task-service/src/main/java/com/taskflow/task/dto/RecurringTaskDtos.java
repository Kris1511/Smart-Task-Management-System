package com.taskflow.task.dto;

import java.time.Instant;
import java.time.LocalDate;

import com.taskflow.task.dto.TaskDtos.PersonRef;
import com.taskflow.task.dto.TaskDtos.ProjectSummary;
import com.taskflow.task.entity.RecurrenceFrequency;
import com.taskflow.task.entity.RecurringTaskStatus;
import com.taskflow.task.entity.TaskPriority;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** /api/tasks/recurring. Dates are calendar dates in the rule's time zone. */
public final class RecurringTaskDtos {

	private RecurringTaskDtos() {
	}

	/**
	 * What the tasks look like and when they are created. Used to create a rule and to replace all its fields.
	 *
	 * @param projectId required when creating; a rule cannot move, so it is ignored afterwards
	 * @param priority default MEDIUM
	 * @param interval every how many days, weeks or months; default 1
	 * @param endDate the last possible date; null = no end
	 * @param timeZone IANA name; decides when a day begins and ends
	 * @param createDaysBefore the task is created this many days before it is due; default 0 = on the same day
	 * @param version when changing, as for tasks: 409 if somebody changed the rule since; null = do not check
	 */
	public record RecurringTaskRequest(
			Long projectId,
			@NotBlank @Size(max = 200) String title,
			@Size(max = 5000) String description,
			Long assigneeUserId,
			TaskPriority priority,
			@Min(1) @Max(TaskDtos.MAX_ESTIMATE_MINUTES) Integer estimatedMinutes,
			@NotNull RecurrenceFrequency frequency,
			@Min(1) @Max(365) Integer interval,
			@NotNull LocalDate startDate,
			LocalDate endDate,
			@NotBlank @Size(max = 64) String timeZone,
			@Min(0) @Max(30) Integer createDaysBefore,
			Long version) {
	}

	/**
	 * @param nextDate the due date of the next task; null while paused and after the end
	 * @param nextRunAt when that task is created
	 */
	public record RecurringTaskResponse(
			long id,
			ProjectSummary project,
			String title,
			String description,
			PersonRef assignee,
			TaskPriority priority,
			Integer estimatedMinutes,
			RecurrenceFrequency frequency,
			int interval,
			LocalDate startDate,
			LocalDate endDate,
			String timeZone,
			int createDaysBefore,
			RecurringTaskStatus status,
			LocalDate nextDate,
			Instant nextRunAt,
			PersonRef createdBy,
			long version,
			boolean canEdit) {
	}
}
