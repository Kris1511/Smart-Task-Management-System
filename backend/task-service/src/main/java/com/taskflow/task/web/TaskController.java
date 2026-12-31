package com.taskflow.task.web;

import java.net.URI;
import java.time.Instant;
import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.taskflow.common.security.CurrentUser;
import com.taskflow.common.web.PageResponse;
import com.taskflow.task.dto.TaskDtos.CommentRequest;
import com.taskflow.task.dto.TaskDtos.CommentResponse;
import com.taskflow.task.dto.TaskDtos.CommentVersion;
import com.taskflow.task.dto.TaskDtos.CreateTaskRequest;
import com.taskflow.task.dto.TaskDtos.ProjectProgress;
import com.taskflow.task.dto.TaskDtos.ReassignRequest;
import com.taskflow.task.dto.TaskDtos.TaskEventResponse;
import com.taskflow.task.dto.TaskDtos.TaskResponse;
import com.taskflow.task.dto.TaskDtos.UpdateStatusRequest;
import com.taskflow.task.dto.TaskDtos.UpdateTaskRequest;
import com.taskflow.task.entity.TaskPriority;
import com.taskflow.task.entity.TaskStatus;
import com.taskflow.task.service.TaskActivityService;
import com.taskflow.task.service.TaskCommentService;
import com.taskflow.task.service.TaskReassignService;
import com.taskflow.task.service.TaskService;
import com.taskflow.task.service.TaskService.TaskFilter;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

/** /api/tasks — FR-05 (tasks), FR-06 (status, comments), FR-09 (filters). Every rule is enforced in the services. */
@Tag(name = "Tasks")
@RestController
@RequestMapping("/api/tasks")
public class TaskController {

	private final TaskService tasks;
	private final TaskCommentService comments;
	private final TaskActivityService activity;
	private final TaskReassignService reassignment;

	public TaskController(TaskService tasks, TaskCommentService comments, TaskActivityService activity,
			TaskReassignService reassignment) {
		this.tasks = tasks;
		this.comments = comments;
		this.activity = activity;
		this.reassignment = reassignment;
	}

	@Operation(summary = "Create a task",
			description = "For the managers of the project. The assignee must be an active member of it.")
	@ApiResponse(responseCode = "201", useReturnTypeSchema = true)
	@PostMapping
	public ResponseEntity<TaskResponse> create(@Valid @RequestBody CreateTaskRequest request, CurrentUser actor) {
		TaskResponse created = tasks.create(request, actor);
		return ResponseEntity.created(URI.create("/api/tasks/" + created.id())).body(created);
	}

	@Operation(summary = "Find tasks", description = "Only in projects you can see.")
	@GetMapping
	public PageResponse<TaskResponse> list(
			@RequestParam(required = false) String q,
			@RequestParam(required = false) Long projectId,
			@RequestParam(required = false) TaskStatus status,
			@RequestParam(required = false) TaskPriority priority,
			@RequestParam(required = false) String assignee,
			@RequestParam(required = false) Instant dueFrom,
			@RequestParam(required = false) Instant dueTo,
			@RequestParam(defaultValue = "false") boolean overdue,
			@RequestParam(defaultValue = "false") boolean open,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size,
			@RequestParam(required = false) String sort,
			CurrentUser actor) {
		TaskFilter filter = new TaskFilter(q, projectId, status, priority, assignee, dueFrom, dueTo, overdue, open);
		return tasks.search(filter, page, size, sort, actor);
	}

	/** Gives several tasks to one person: all of them or, if one cannot be moved, none. */
	@Operation(summary = "Give several tasks to one person",
			description = "All of them or, if one cannot be moved, none.")
	@PostMapping("/reassign")
	public List<TaskResponse> reassign(@Valid @RequestBody ReassignRequest request, CurrentUser actor) {
		return reassignment.reassign(request, actor);
	}

	/** Task counts per project, e.g. {@code ?projectIds=1,2,3}. Projects the caller cannot see are left out. */
	@Operation(summary = "The number of tasks per project", description = "Projects you cannot see are left out.")
	@GetMapping("/progress")
	public List<ProjectProgress> progress(@RequestParam List<Long> projectIds, CurrentUser actor) {
		return activity.progress(projectIds, actor);
	}

	@Operation(summary = "One task")
	@GetMapping("/{taskId}")
	public TaskResponse get(@PathVariable long taskId, CurrentUser actor) {
		return tasks.get(taskId, actor);
	}

	@Operation(summary = "Change a task",
			description = "For the managers of the project. Replaces all fields: one that is left out is cleared. With "
				+ "`version`, the answer is 409 if somebody has changed the task since.")
	@PutMapping("/{taskId}")
	public TaskResponse update(@PathVariable long taskId, @Valid @RequestBody UpdateTaskRequest request,
			CurrentUser actor) {
		return tasks.update(taskId, request, actor);
	}

	@Operation(summary = "Change the status of a task",
			description = "Also for the assignee. Which values are possible now is in `allowedStatuses` of the task.")
	@PatchMapping("/{taskId}/status")
	public TaskResponse changeStatus(@PathVariable long taskId, @Valid @RequestBody UpdateStatusRequest request,
			CurrentUser actor) {
		return tasks.changeStatus(taskId, request.status(), request.overrideDependencies(), actor);
	}

	/** Deletes (soft) the task. */
	@Operation(summary = "Delete a task")
	@ApiResponse(responseCode = "204")
	@DeleteMapping("/{taskId}")
	public ResponseEntity<Void> delete(@PathVariable long taskId, CurrentUser actor) {
		tasks.delete(taskId, actor);
		return ResponseEntity.noContent().build();
	}

	@Operation(summary = "The comments on a task")
	@GetMapping("/{taskId}/comments")
	public List<CommentResponse> comments(@PathVariable long taskId, CurrentUser actor) {
		return comments.list(taskId, actor);
	}

	@Operation(summary = "Add a comment", description = "`@` followed by the full name of a member mentions that person.")
	@ApiResponse(responseCode = "201", useReturnTypeSchema = true)
	@PostMapping("/{taskId}/comments")
	public ResponseEntity<CommentResponse> addComment(@PathVariable long taskId,
			@Valid @RequestBody CommentRequest request, CurrentUser actor) {
		CommentResponse created = comments.add(taskId, request.body(), actor);
		return ResponseEntity.created(URI.create("/api/tasks/" + taskId + "/comments/" + created.id())).body(created);
	}

	/** The author only. */
	@Operation(summary = "Change your own comment", description = "The earlier text is kept.")
	@PutMapping("/{taskId}/comments/{commentId}")
	public CommentResponse editComment(@PathVariable long taskId, @PathVariable long commentId,
			@Valid @RequestBody CommentRequest request, CurrentUser actor) {
		return comments.edit(taskId, commentId, request.body(), actor);
	}

	/** The author and the project's managers. */
	@Operation(summary = "Delete a comment", description = "For its author and the managers of the project.")
	@ApiResponse(responseCode = "204")
	@DeleteMapping("/{taskId}/comments/{commentId}")
	public ResponseEntity<Void> deleteComment(@PathVariable long taskId, @PathVariable long commentId, CurrentUser actor) {
		comments.delete(taskId, commentId, actor);
		return ResponseEntity.noContent().build();
	}

	/** Earlier texts of the comment, newest first. */
	@Operation(summary = "The earlier texts of a comment")
	@GetMapping("/{taskId}/comments/{commentId}/versions")
	public List<CommentVersion> commentVersions(@PathVariable long taskId, @PathVariable long commentId, CurrentUser actor) {
		return comments.earlierVersions(taskId, commentId, actor);
	}

	@Operation(summary = "What has happened to a task")
	@GetMapping("/{taskId}/history")
	public List<TaskEventResponse> history(@PathVariable long taskId, CurrentUser actor) {
		return activity.history(taskId, actor);
	}
}
