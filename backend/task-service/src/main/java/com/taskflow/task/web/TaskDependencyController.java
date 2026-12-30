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

import jakarta.validation.Valid;

/** /api/tasks/{taskId}/dependencies — which tasks this one waits for, and which wait for it. */
@RestController
@RequestMapping("/api/tasks/{taskId}/dependencies")
public class TaskDependencyController {

	private final TaskDependencyService dependencies;

	public TaskDependencyController(TaskDependencyService dependencies) {
		this.dependencies = dependencies;
	}

	@GetMapping
	public TaskDependencies get(@PathVariable long taskId, CurrentUser actor) {
		return dependencies.get(taskId, actor);
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public TaskDependencies add(@PathVariable long taskId, @Valid @RequestBody AddDependencyRequest request,
			CurrentUser actor) {
		return dependencies.add(taskId, request.predecessorTaskId(), actor);
	}

	@DeleteMapping("/{predecessorTaskId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void remove(@PathVariable long taskId, @PathVariable long predecessorTaskId, CurrentUser actor) {
		dependencies.remove(taskId, predecessorTaskId, actor);
	}
}
