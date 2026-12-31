package com.taskflow.task.web;

import java.net.URI;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.taskflow.common.security.CurrentUser;
import com.taskflow.common.web.PageResponse;
import com.taskflow.task.dto.RecurringTaskDtos.RecurringTaskRequest;
import com.taskflow.task.dto.RecurringTaskDtos.RecurringTaskResponse;
import com.taskflow.task.service.RecurringTaskService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

/** /api/tasks/recurring — rules that create tasks again and again. */
@Tag(name = "Recurring tasks")
@RestController
@RequestMapping("/api/tasks/recurring")
public class RecurringTaskController {

	private final RecurringTaskService rules;

	public RecurringTaskController(RecurringTaskService rules) {
		this.rules = rules;
	}

	@Operation(summary = "List the rules")
	@GetMapping
	public PageResponse<RecurringTaskResponse> list(@RequestParam(required = false) Long projectId,
			@RequestParam(defaultValue = "false") boolean includeEnded, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size, CurrentUser actor) {
		return rules.list(projectId, includeEnded, page, size, actor);
	}

	@Operation(summary = "One rule")
	@GetMapping("/{id}")
	public RecurringTaskResponse get(@PathVariable long id, CurrentUser actor) {
		return rules.get(id, actor);
	}

	@Operation(summary = "Create a rule",
			description = "For the managers of the project. The rule creates its tasks by itself, some days before they are "
				+ "due.")
	@ApiResponse(responseCode = "201", useReturnTypeSchema = true)
	@PostMapping
	public ResponseEntity<RecurringTaskResponse> create(@Valid @RequestBody RecurringTaskRequest request,
			CurrentUser actor) {
		RecurringTaskResponse created = rules.create(request, actor);
		return ResponseEntity.created(URI.create("/api/tasks/recurring/" + created.id())).body(created);
	}

	@Operation(summary = "Change a rule", description = "Holds for the tasks it creates from now on.")
	@PutMapping("/{id}")
	public RecurringTaskResponse update(@PathVariable long id, @Valid @RequestBody RecurringTaskRequest request,
			CurrentUser actor) {
		return rules.update(id, request, actor);
	}

	@Operation(summary = "Pause a rule")
	@PostMapping("/{id}/pause")
	public RecurringTaskResponse pause(@PathVariable long id, CurrentUser actor) {
		return rules.pause(id, actor);
	}

	@Operation(summary = "Resume a paused rule")
	@PostMapping("/{id}/resume")
	public RecurringTaskResponse resume(@PathVariable long id, CurrentUser actor) {
		return rules.resume(id, actor);
	}

	/** For good; the tasks it created stay. */
	@Operation(summary = "End a rule for good", description = "The tasks it has created stay.")
	@PostMapping("/{id}/end")
	public RecurringTaskResponse end(@PathVariable long id, CurrentUser actor) {
		return rules.end(id, actor);
	}
}
