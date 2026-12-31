package com.taskflow.task.dto;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import com.taskflow.task.entity.TaskEventType;
import com.taskflow.task.entity.TaskPriority;
import com.taskflow.task.entity.TaskStatus;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Request/response contracts for the task module. Entities never leave the module. */
public final class TaskDtos {

	/** 1000 hours. */
	public static final int MAX_ESTIMATE_MINUTES = 60_000;

	private TaskDtos() {
	}

	/**
	 * {@code status} defaults to TODO and {@code priority} to MEDIUM. {@code assigneeUserId} is optional
	 * and must be an active member of the project. {@code dueAt} is a UTC instant.
	 */
	public record CreateTaskRequest(
			@Schema(example = "1") @NotNull Long projectId,
			@Schema(example = "Write the first page") @NotBlank @Size(max = 200) String title,
			@Schema(example = "About 300 words") @Size(max = 5000) String description,
			@Schema(example = "12") Long assigneeUserId,
			@Schema(example = "TODO") TaskStatus status,
			@Schema(example = "HIGH") TaskPriority priority,
			@Schema(example = "2027-01-31T16:00:00Z") Instant dueAt,
			@Schema(example = "120") @Min(1) @Max(MAX_ESTIMATE_MINUTES) Integer estimatedMinutes) {
	}

	/**
	 * Full replacement of the editable fields; null assignee, description, due date or estimate clears it.
	 *
	 * @param version the version the caller was looking at; if somebody changed the task since, the answer is 409. Null
	 * = do not check
	 * @param overrideDependencies managers only: DONE although the task still waits for others
	 */
	public record UpdateTaskRequest(
			@Schema(example = "Write the first page") @NotBlank @Size(max = 200) String title,
			@Schema(example = "About 300 words") @Size(max = 5000) String description,
			@Schema(example = "12") Long assigneeUserId,
			@Schema(example = "IN_PROGRESS") @NotNull TaskStatus status,
			@Schema(example = "URGENT") @NotNull TaskPriority priority,
			@Schema(example = "2027-01-31T16:00:00Z") Instant dueAt,
			@Schema(example = "180") @Min(1) @Max(MAX_ESTIMATE_MINUTES) Integer estimatedMinutes,
			@Schema(example = "3") Long version,
			@Schema(example = "false") Boolean overrideDependencies) {
	}

	/** {@code overrideDependencies}: managers only, DONE although the task still waits for others. */
	public record UpdateStatusRequest(
			@Schema(example = "IN_REVIEW") @NotNull TaskStatus status,
			@Schema(example = "false") Boolean overrideDependencies) {
	}

	/** Gives the tasks to one person. */
	public record ReassignRequest(
			@Schema(example = "[1, 2]") @NotEmpty @Size(max = 50) List<@NotNull Long> taskIds,
			@Schema(example = "12") @NotNull Long assigneeUserId) {
	}

	public record AddDependencyRequest(@Schema(example = "2") @NotNull Long predecessorTaskId) {
	}

	/** To add a comment, and to change its text. */
	public record CommentRequest(
			@Schema(example = "@Anna Example, the draft is ready.") @NotBlank @Size(max = 2000) String body) {
	}

	public record PersonRef(long id, String fullName) {
	}

	public record ProjectSummary(long id, String name) {
	}

	/**
	 * A task as seen by the caller. The {@code can*} flags say what the caller may do; the server checks
	 * the same rules on every write.
	 *
	 * @param openDependencies unfinished tasks this one waits for; 0 once it is done itself
	 * @param recurringTaskId the recurring rule that created the task, or null
	 * @param allowedStatuses what the caller may change the status to; empty if they may not change it
	 */
	public record TaskResponse(
			long id,
			ProjectSummary project,
			String title,
			String description,
			TaskStatus status,
			TaskPriority priority,
			PersonRef assignee,
			PersonRef reporter,
			Instant dueAt,
			boolean overdue,
			Integer estimatedMinutes,
			long openDependencies,
			Long recurringTaskId,
			Instant completedAt,
			Instant createdAt,
			Instant updatedAt,
			long version,
			boolean projectArchived,
			boolean canEdit,
			boolean canChangeStatus,
			List<TaskStatus> allowedStatuses,
			boolean canComment) {
	}

	/** Another task of the same project, as shown in a list of dependencies. */
	public record TaskLink(long id, String title, TaskStatus status, PersonRef assignee, Instant dueAt) {
	}

	/** {@code waitsFor}: must be done first. {@code neededBy}: wait for this one. */
	public record TaskDependencies(List<TaskLink> waitsFor, List<TaskLink> neededBy) {
	}

	/**
	 * @param editedAt when the present text was written, if it is not the first one; the earlier ones can be asked for
	 * @param mentions the people addressed with @
	 */
	public record CommentResponse(long id, PersonRef author, String body, Instant createdAt, Instant editedAt,
			List<Mention> mentions, boolean canEdit, boolean canDelete) {
	}

	/** {@code name} is what stands after the @ in the comment. */
	public record Mention(long userId, String name) {
	}

	/** A text the comment had before. */
	public record CommentVersion(String body, Instant writtenAt) {
	}

	/**
	 * A history entry. Values are status/priority names, ISO instants (due date) or assignee names;
	 * null means "none".
	 */
	public record TaskEventResponse(long id, TaskEventType type, PersonRef actor, String oldValue, String newValue,
			Instant createdAt) {
	}

	/** Task counts of one project: by status, plus open tasks that are past due. */
	public record ProjectProgress(long projectId, long total, long done, long overdue, Map<TaskStatus, Long> byStatus) {
	}
}
