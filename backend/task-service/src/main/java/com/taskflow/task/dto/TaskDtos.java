package com.taskflow.task.dto;

import java.time.Instant;
import java.util.Map;

import com.taskflow.task.entity.TaskEventType;
import com.taskflow.task.entity.TaskPriority;
import com.taskflow.task.entity.TaskStatus;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Request/response contracts for the task module. Entities never leave the module. */
public final class TaskDtos {

	private TaskDtos() {
	}

	/**
	 * {@code status} defaults to TODO and {@code priority} to MEDIUM. {@code assigneeUserId} is optional
	 * and must be an active member of the project. {@code dueAt} is a UTC instant.
	 */
	public record CreateTaskRequest(
			@NotNull Long projectId,
			@NotBlank @Size(max = 200) String title,
			@Size(max = 5000) String description,
			Long assigneeUserId,
			TaskStatus status,
			TaskPriority priority,
			Instant dueAt) {
	}

	/** Full replacement of the editable fields; null assignee, description or due date clears it. */
	public record UpdateTaskRequest(
			@NotBlank @Size(max = 200) String title,
			@Size(max = 5000) String description,
			Long assigneeUserId,
			@NotNull TaskStatus status,
			@NotNull TaskPriority priority,
			Instant dueAt) {
	}

	public record UpdateStatusRequest(@NotNull TaskStatus status) {
	}

	public record AddCommentRequest(@NotBlank @Size(max = 2000) String body) {
	}

	public record PersonRef(long id, String fullName) {
	}

	public record ProjectSummary(long id, String name) {
	}

	/**
	 * A task as seen by the caller. The {@code can*} flags say what the caller may do; the server checks
	 * the same rules on every write.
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
			Instant completedAt,
			Instant createdAt,
			Instant updatedAt,
			boolean projectArchived,
			boolean canEdit,
			boolean canChangeStatus,
			boolean canComment) {
	}

	public record CommentResponse(long id, PersonRef author, String body, Instant createdAt) {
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
