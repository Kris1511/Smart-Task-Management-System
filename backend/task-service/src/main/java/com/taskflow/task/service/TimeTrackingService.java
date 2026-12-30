package com.taskflow.task.service;

import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.taskflow.auth.api.UserDirectory;
import com.taskflow.auth.api.UserSummary;
import com.taskflow.common.error.Exceptions.BadRequestException;
import com.taskflow.common.error.Exceptions.ConflictException;
import com.taskflow.common.error.Exceptions.ForbiddenException;
import com.taskflow.common.error.Exceptions.NotFoundException;
import com.taskflow.common.security.CurrentUser;
import com.taskflow.project.api.ProjectDirectory;
import com.taskflow.project.api.ProjectRef;
import com.taskflow.task.dto.TaskDtos.ProjectSummary;
import com.taskflow.task.dto.TimeDtos.MyTime;
import com.taskflow.task.dto.TimeDtos.TaskTime;
import com.taskflow.task.dto.TimeDtos.TimeEntry;
import com.taskflow.task.dto.TimeDtos.TimeEntryRequest;
import com.taskflow.task.dto.TimeDtos.TimedTask;
import com.taskflow.task.entity.Task;
import com.taskflow.task.entity.TaskTimeEntry;
import com.taskflow.task.repository.TaskRepository;
import com.taskflow.task.repository.TaskTimeEntryRepository;
import com.taskflow.task.service.TaskService.Loaded;

/**
 * Time spent on tasks. People record their own time, on tasks whose status they may change. Everybody who sees a task sees
 * the total; single entries only the person and the project's managers, who may also delete them.
 *
 * <p>A person's entries never overlap: every change takes the person's lock first and then looks for others. Methods that
 * write are READ_COMMITTED for that reason, see {@link TaskLocks}.
 */
@Service
public class TimeTrackingService {

	static final Duration MAX_MANUAL = Duration.ofHours(24);
	static final Duration MAX_AGE = Duration.ofDays(366);
	static final Duration MAX_PERIOD = Duration.ofDays(35);
	private static final long NO_ENTRY = 0;

	private final TaskTimeEntryRepository entries;
	private final TaskService taskService;
	private final TaskRepository tasks;
	private final TaskLocks locks;
	private final ProjectDirectory projects;
	private final UserDirectory users;

	TimeTrackingService(TaskTimeEntryRepository entries, TaskService taskService, TaskRepository tasks, TaskLocks locks,
			ProjectDirectory projects, UserDirectory users) {
		this.entries = entries;
		this.taskService = taskService;
		this.tasks = tasks;
		this.locks = locks;
		this.projects = projects;
		this.users = users;
	}

	@Transactional(readOnly = true)
	public TaskTime ofTask(long taskId, CurrentUser actor) {
		Loaded loaded = taskService.load(taskId, actor);
		List<TaskTimeEntry> visible = loaded.project().canManage() ? entries.findByTaskIdOrderByStartedAtDescIdDesc(taskId)
				: entries.findByTaskIdAndUserIdOrderByStartedAtDescIdDesc(taskId, actor.id());
		Long seconds = entries.sumSeconds(taskId);
		return new TaskTime(loaded.task().getEstimatedMinutes(), seconds == null ? 0 : seconds, toResponses(visible, actor),
				!loaded.project().archived() && TaskService.isAssigneeOrManager(loaded, actor));
	}

	@Transactional(readOnly = true)
	public MyTime mine(Instant from, Instant to, CurrentUser actor) {
		if (!from.isBefore(to) || from.plus(MAX_PERIOD).isBefore(to)) {
			throw new BadRequestException("'to' must be after 'from', by at most " + MAX_PERIOD.toDays() + " days.");
		}
		List<TimeEntry> found = toResponses(entries.findOfUser(actor.id(), from, to), actor);
		long seconds = found.stream().filter(e -> e.seconds() != null).mapToLong(TimeEntry::seconds).sum();
		return new MyTime(from, to, seconds, found);
	}

	@Transactional(readOnly = true)
	public Optional<TimeEntry> runningTimer(CurrentUser actor) {
		return entries.findByUserIdAndEndedAtIsNull(actor.id()).map(e -> toResponse(e, actor));
	}

	@Transactional(isolation = Isolation.READ_COMMITTED)
	public TimeEntry startTimer(long taskId, CurrentUser actor) {
		requireTrackable(taskId, actor);
		locks.time(actor.id());
		if (entries.findByUserIdAndEndedAtIsNull(actor.id()).isPresent()) {
			throw new ConflictException("Your timer is already running. Stop it first.");
		}
		return toResponse(entries.saveAndFlush(new TaskTimeEntry(taskId, actor.id(), taskService.now())), actor);
	}

	/** Always possible, also if the task was deleted or the person lost access to it meanwhile. */
	@Transactional(isolation = Isolation.READ_COMMITTED)
	public TimeEntry stopTimer(CurrentUser actor) {
		locks.time(actor.id());
		TaskTimeEntry entry = entries.findByUserIdAndEndedAtIsNull(actor.id())
				.orElseThrow(() -> new ConflictException("No timer is running."));
		entry.stop(taskService.now());
		return toResponse(entries.saveAndFlush(entry), actor);
	}

	@Transactional(isolation = Isolation.READ_COMMITTED)
	public TimeEntry add(long taskId, TimeEntryRequest request, CurrentUser actor) {
		requireTrackable(taskId, actor);
		return save(new TaskTimeEntry(taskId, actor.id(), taskService.now()), NO_ENTRY, request, actor);
	}

	/** One's own finished entries only: nobody rewrites somebody else's time. */
	@Transactional(isolation = Isolation.READ_COMMITTED)
	public TimeEntry update(long entryId, TimeEntryRequest request, CurrentUser actor) {
		TaskTimeEntry entry = entries.findById(entryId).filter(e -> e.getUserId() == actor.id())
				.orElseThrow(() -> notFound(entryId));
		requireTrackable(entry.getTaskId(), actor);
		if (entry.isRunning()) {
			throw new ConflictException("The timer is still running. Stop it first.");
		}
		return save(entry, entryId, request, actor);
	}

	/** One's own entry, or any entry in a project the caller manages. */
	@Transactional
	public void delete(long entryId, CurrentUser actor) {
		TaskTimeEntry entry = entries.findById(entryId).orElseThrow(() -> notFound(entryId));
		Loaded loaded;
		try {
			loaded = taskService.load(entry.getTaskId(), actor);
		} catch (NotFoundException e) {
			throw notFound(entryId);
		}
		if (entry.getUserId() != actor.id() && !loaded.project().canManage()) {
			throw notFound(entryId); // other people's entries are not shown to members either
		}
		TaskService.requireWritable(loaded);
		entries.delete(entry);
	}

	private TimeEntry save(TaskTimeEntry entry, long entryId, TimeEntryRequest request, CurrentUser actor) {
		Instant start = TaskService.micros(request.startedAt());
		Instant end = TaskService.micros(request.endedAt());
		Instant now = taskService.now();
		if (!start.isBefore(end)) {
			throw invalid("endedAt", "The end must be after the start.");
		}
		if (end.isAfter(now)) {
			throw invalid("endedAt", "Time can only be recorded once it has passed.");
		}
		if (Duration.between(start, end).compareTo(MAX_MANUAL) > 0) {
			throw invalid("endedAt", "One entry can be at most " + MAX_MANUAL.toHours() + " hours.");
		}
		if (start.isBefore(now.minus(MAX_AGE))) {
			throw invalid("startedAt", "The start can be at most a year ago.");
		}
		locks.time(actor.id());
		if (entries.existsOverlap(actor.id(), entryId, start, end)) {
			throw new ConflictException("You already recorded time in this period. Your entries cannot overlap.");
		}
		entry.set(start, end, TaskService.blankToNull(request.note()));
		return toResponse(entries.saveAndFlush(entry), actor);
	}

	private void requireTrackable(long taskId, CurrentUser actor) {
		Loaded loaded = taskService.load(taskId, actor);
		if (!TaskService.isAssigneeOrManager(loaded, actor)) {
			throw new ForbiddenException("Only the task's assignee or the project's managers can record time on it.");
		}
		TaskService.requireWritable(loaded);
	}

	private static BadRequestException invalid(String field, String message) {
		BadRequestException e = new BadRequestException(message);
		e.withFieldError(field, message);
		return e;
	}

	private static NotFoundException notFound(long entryId) {
		return new NotFoundException("Time entry " + entryId + " was not found.");
	}

	private TimeEntry toResponse(TaskTimeEntry entry, CurrentUser actor) {
		return toResponses(List.of(entry), actor).get(0);
	}

	private List<TimeEntry> toResponses(Collection<TaskTimeEntry> found, CurrentUser actor) {
		if (found.isEmpty()) {
			return List.of();
		}
		Map<Long, Task> live = tasks.findAllById(found.stream().map(TaskTimeEntry::getTaskId).distinct().toList()).stream()
				.filter(t -> !t.isDeleted()).collect(Collectors.toMap(Task::getId, Function.identity()));
		Map<Long, ProjectRef> visible = projects
				.viewable(live.values().stream().map(Task::getProjectId).distinct().toList(), actor);
		Map<Long, UserSummary> people = users
				.findByIds(found.stream().map(TaskTimeEntry::getUserId).collect(Collectors.toSet()));
		return found.stream().map(e -> {
			Task task = live.get(e.getTaskId());
			ProjectRef project = task == null ? null : visible.get(task.getProjectId());
			boolean writable = project != null && !project.archived();
			boolean own = e.getUserId() == actor.id();
			return new TimeEntry(e.getId(),
					project == null ? null
							: new TimedTask(task.getId(), task.getTitle(), new ProjectSummary(project.id(), project.name())),
					TaskService.person(e.getUserId(), people), e.getStartedAt(), e.getEndedAt(), e.seconds(), e.isManual(),
					e.getNote(),
					writable && own && !e.isRunning() && TaskService.isAssigneeOrManager(new Loaded(task, project), actor),
					writable && (own || project.canManage()));
		}).toList();
	}
}
