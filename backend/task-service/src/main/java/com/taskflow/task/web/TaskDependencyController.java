package com.taskflow.task.web;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.taskflow.common.security.CurrentUser;
import com.taskflow.task.dto.TaskDtos.AddDependencyRequest;
import com.taskflow.task.dto.TaskDtos.TaskDependencies;
import com.taskflow.task.service.TaskDependencyService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

/** /api/tasks/{taskId}/dependencies — which tasks this one waits for, and which wait for it. */
@Tag(name = "Task dependencies")
@RestController
@RequestMapping("/api/tasks/{taskId}/dependencies")
public class TaskDependencyController {

	private final TaskDependencyService dependencies;

	public TaskDependencyController(TaskDependencyService dependencies) {
		this.dependencies = dependencies;
	}

	@Operation(summary = "What a task waits for, and what waits for it")
	@GetMapping
	public TaskDependencies get(@PathVariable long taskId, CurrentUser actor) {
		return dependencies.get(taskId, actor);
	}

	@Operation(summary = "Let a task wait for another one",
			description = "Of the same project. 409 if the two would then wait for each other.")
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public TaskDependencies add(@PathVariable long taskId, @Valid @RequestBody AddDependencyRequest request,
			CurrentUser actor) {
		return dependencies.add(taskId, request.predecessorTaskId(), actor);
	}

	@Operation(summary = "Do not wait for a task any longer")
	@DeleteMapping("/{predecessorTaskId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void remove(@PathVariable long taskId, @PathVariable long predecessorTaskId, CurrentUser actor) {
		dependencies.remove(taskId, predecessorTaskId, actor);
	}
}
