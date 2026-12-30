package com.taskflow.task.web;

import java.net.URI;
import java.time.Instant;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.taskflow.common.security.CurrentUser;
import com.taskflow.task.dto.TimeDtos.MyTime;
import com.taskflow.task.dto.TimeDtos.TaskTime;
import com.taskflow.task.dto.TimeDtos.TimeEntry;
import com.taskflow.task.dto.TimeDtos.TimeEntryRequest;
import com.taskflow.task.service.TimeTrackingService;

import jakarta.validation.Valid;

/** Time tracking: the time of a task, the caller's own time and timer. */
@RestController
@RequestMapping("/api/tasks")
public class TimeTrackingController {

	private final TimeTrackingService time;

	public TimeTrackingController(TimeTrackingService time) {
		this.time = time;
	}

	@GetMapping("/{taskId}/time")
	public TaskTime ofTask(@PathVariable long taskId, CurrentUser actor) {
		return time.ofTask(taskId, actor);
	}

	@PostMapping("/{taskId}/time")
	public ResponseEntity<TimeEntry> add(@PathVariable long taskId, @Valid @RequestBody TimeEntryRequest request,
			CurrentUser actor) {
		TimeEntry created = time.add(taskId, request, actor);
		return ResponseEntity.created(URI.create("/api/tasks/time/" + created.id())).body(created);
	}

	/** The caller's own entries that start in {@code from ≤ startedAt < to}. */
	@GetMapping("/time/mine")
	public MyTime mine(@RequestParam Instant from, @RequestParam Instant to, CurrentUser actor) {
		return time.mine(from, to, actor);
	}

	@PutMapping("/time/{entryId}")
	public TimeEntry update(@PathVariable long entryId, @Valid @RequestBody TimeEntryRequest request, CurrentUser actor) {
		return time.update(entryId, request, actor);
	}

	@DeleteMapping("/time/{entryId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@PathVariable long entryId, CurrentUser actor) {
		time.delete(entryId, actor);
	}

	/** The caller's running timer, or 204 if none is running. */
	@GetMapping("/timer")
	public ResponseEntity<TimeEntry> timer(CurrentUser actor) {
		return time.runningTimer(actor).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.noContent().build());
	}

	@PostMapping("/{taskId}/timer")
	@ResponseStatus(HttpStatus.CREATED)
	public TimeEntry start(@PathVariable long taskId, CurrentUser actor) {
		return time.startTimer(taskId, actor);
	}

	@PostMapping("/timer/stop")
	public TimeEntry stop(CurrentUser actor) {
		return time.stopTimer(actor);
	}
}
