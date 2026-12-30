package com.taskflow.task.service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.taskflow.auth.api.UserDirectory;
import com.taskflow.auth.api.UserSummary;
import com.taskflow.common.cache.ProjectCache;
import com.taskflow.common.error.Exceptions.BadRequestException;
import com.taskflow.common.error.Exceptions.ConflictException;
import com.taskflow.common.error.Exceptions.ForbiddenException;
import com.taskflow.common.error.Exceptions.NotFoundException;
import com.taskflow.common.security.CurrentUser;
import com.taskflow.common.web.PageQuery;
import com.taskflow.common.web.PageResponse;
import com.taskflow.project.api.ProjectDirectory;
import com.taskflow.project.api.ProjectRef;
import com.taskflow.task.api.TaskNotificationEvent;
import com.taskflow.task.api.TaskNotificationEvent.Kind;
import com.taskflow.task.dto.TaskDtos.CreateTaskRequest;
import com.taskflow.task.dto.TaskDtos.PersonRef;
import com.taskflow.task.dto.TaskDtos.ProjectSummary;
import com.taskflow.task.dto.TaskDtos.TaskResponse;
import com.taskflow.task.dto.TaskDtos.UpdateTaskRequest;
import com.taskflow.task.entity.Task;
import com.taskflow.task.entity.TaskEvent;
import com.taskflow.task.entity.TaskEventType;
import com.taskflow.task.entity.TaskPriority;
import com.taskflow.task.entity.TaskStatus;
import com.taskflow.task.repository.TaskDependencyRepository;
import com.taskflow.task.repository.TaskDependencyRepository.OpenPredecessors;
import com.taskflow.task.repository.TaskEventRepository;
import com.taskflow.task.repository.TaskRepository;

/**
 * Tasks (FR-05, FR-06, FR-09). Access follows the task's project ({@link ProjectDirectory}):
 * <ul>
 * <li><b>view, comment</b> — anyone who can view the project; others get 404 for the task;</li>
 * <li><b>create, edit, assign, delete</b> — the project's managers (ADMIN, or PROJECT_MANAGER with
 * project role OWNER/MANAGER); other members get 403;</li>
 * <li><b>change status</b> — the project's managers and the task's assignee, within the workflow rules
 * ({@link TaskStatus#canBecome}) and not to DONE while the task waits for others;</li>
 * <li>tasks of an archived project are read-only (409).</li>
 * </ul>
 */
@Service
public class TaskService {

	/** API sort name → entity property. Status and priority sort in workflow / severity order. */
	private static final Map<String, String> SORTABLE = Map.of("title", "title", "status", "statusRank", "priority",
			"priorityRank", "dueAt", "dueAt", "createdAt", "createdAt", "updatedAt", "updatedAt");
	private static final Sort DEFAULT_SORT = Sort.by(Sort.Order.asc("dueAt"), Sort.Order.desc("priorityRank"));

	private final TaskRepository tasks;
	private final TaskEventRepository events;
	private final TaskDependencyRepository dependencies;
	private final TaskLocks locks;
	private final ProjectDirectory projects;
	private final UserDirectory users;
	private final ApplicationEventPublisher publisher;
	private final ProjectCache cache;
	private final Clock clock;

	TaskService(TaskRepository tasks, TaskEventRepository events, TaskDependencyRepository dependencies, TaskLocks locks,
			ProjectDirectory projects, UserDirectory users, ApplicationEventPublisher publisher, ProjectCache cache,
			Clock clock) {
		this.tasks = tasks;
		this.events = events;
		this.dependencies = dependencies;
		this.locks = locks;
		this.projects = projects;
		this.users = users;
		this.publisher = publisher;
		this.cache = cache;
		this.clock = clock;
	}

	/** Filters for {@link #search}. {@code assignee}: "me", "unassigned" or a user ID; null for anyone. */
	public record TaskFilter(String q, Long projectId, TaskStatus status, TaskPriority priority, String assignee,
			Instant dueFrom, Instant dueTo, boolean overdue, boolean open) {
	}

	/** A task the caller may view, with its project as the caller sees it. */
	record Loaded(Task task, ProjectRef project) {
	}

	@Transactional
	public TaskResponse create(CreateTaskRequest request, CurrentUser actor) {
		ProjectRef project = projects.requireManage(request.projectId(), actor);
		checkAssignee(project.id(), request.assigneeUserId());
		Instant now = now();
		Task task = new Task(project.id(), request.title().trim(), actor.id(),
				request.status() == null ? TaskStatus.TODO : request.status(),
				request.priority() == null ? TaskPriority.MEDIUM : request.priority(), now);
		task.setDescription(blankToNull(request.description()));
		task.setAssigneeUserId(request.assigneeUserId());
		task.setDueAt(micros(request.dueAt()));
		task.setEstimatedMinutes(request.estimatedMinutes());
		tasks.saveAndFlush(task);
		cache.projectChanged(project.id());
		record(task, actor, TaskEventType.CREATED, null, null, now);
		if (task.getAssigneeUserId() != null) {
			notify(Kind.ASSIGNED, task, actor, null, null, null, List.of());
		}
		return toResponses(List.of(task), actor, Map.of(project.id(), project)).get(0);
	}

	/**
	 * Tasks in the projects the caller can view. Without a project filter, archived projects are left out;
	 * with one, that project must be visible to the caller (404 otherwise) and may be archived.
	 */
	@Transactional(readOnly = true)
	public PageResponse<TaskResponse> search(TaskFilter filter, int page, int size, String sort, CurrentUser actor) {
		PageRequest pageRequest = dueDateNullsLast(PageQuery.of(page, size, sort, SORTABLE, DEFAULT_SORT));
		Long assigneeId = null;
		boolean unassigned = false;
		if (filter.assignee() != null && !filter.assignee().isBlank()) {
			switch (filter.assignee().trim()) {
				case "me" -> assigneeId = actor.id();
				case "unassigned" -> unassigned = true;
				default -> assigneeId = parseUserId(filter.assignee().trim());
			}
		}
		if (filter.dueFrom() != null && filter.dueTo() != null && !filter.dueTo().isAfter(filter.dueFrom())) {
			throw new BadRequestException("dueTo must be after dueFrom.");
		}
		Collection<Long> projectIds = filter.projectId() != null
				? List.of(projects.requireView(filter.projectId(), actor).id())
				: projects.visibleLiveProjectIds(actor);
		if (projectIds.isEmpty()) {
			return new PageResponse<>(List.of(), page, size, 0, 0);
		}
		Page<Task> result = tasks.search(projectIds, PageQuery.likePattern(filter.q()), filter.status(),
				filter.priority(), assigneeId, unassigned, filter.dueFrom(), filter.dueTo(),
				filter.overdue() ? now() : null, filter.open(), pageRequest);
		return new PageResponse<>(toResponses(result.getContent(), actor, null), result.getNumber(), result.getSize(),
				result.getTotalElements(), result.getTotalPages());
	}

	@Transactional(readOnly = true)
	public TaskResponse get(long taskId, CurrentUser actor) {
		return toResponse(load(taskId, actor), actor);
	}

	/** Full edit (managers only). Each changed field is recorded in the task's history. READ_COMMITTED: see {@link TaskLocks}. */
	@Transactional(isolation = Isolation.READ_COMMITTED)
	public TaskResponse update(long taskId, UpdateTaskRequest request, CurrentUser actor) {
		Loaded loaded = load(taskId, actor);
		requireManager(loaded);
		requireWritable(loaded);
		Task task = loaded.task();
		if (request.version() != null && request.version() != task.getVersion()) {
			throw new ConflictException("This task was changed by someone else. Reload it and make your changes again.");
		}
		Instant now = now();
		List<String> changes = new ArrayList<>();
		Long previousAssignee = task.getAssigneeUserId();
		TaskStatus previousStatus = task.getStatus();
		TaskPriority previousPriority = task.getPriority();

		String title = request.title().trim();
		String description = blankToNull(request.description());
		if (!title.equals(task.getTitle()) || !Objects.equals(description, task.getDescription())) {
			task.setTitle(title);
			task.setDescription(description);
			record(task, actor, TaskEventType.DETAILS_CHANGED, null, null, now);
			changes.add("details");
		}
		if (!Objects.equals(request.assigneeUserId(), task.getAssigneeUserId())) {
			checkAssignee(task.getProjectId(), request.assigneeUserId());
			record(task, actor, TaskEventType.ASSIGNEE_CHANGED, str(task.getAssigneeUserId()),
					str(request.assigneeUserId()), now);
			task.setAssigneeUserId(request.assigneeUserId());
		}
		if (request.status() != task.getStatus()) {
			checkStatusChange(loaded, request.status(), request.overrideDependencies(), actor, now);
			record(task, actor, TaskEventType.STATUS_CHANGED, task.getStatus().name(), request.status().name(), now);
			task.setStatus(request.status(), now);
		}
		if (request.priority() != task.getPriority()) {
			record(task, actor, TaskEventType.PRIORITY_CHANGED, task.getPriority().name(), request.priority().name(),
					now);
			task.setPriority(request.priority());
		}
		Instant dueAt = micros(request.dueAt());
		if (!Objects.equals(dueAt, task.getDueAt())) {
			record(task, actor, TaskEventType.DUE_DATE_CHANGED, str(task.getDueAt()), str(dueAt), now);
			task.setDueAt(dueAt);
			changes.add("due date");
		}
		if (!Objects.equals(request.estimatedMinutes(), task.getEstimatedMinutes())) {
			record(task, actor, TaskEventType.ESTIMATE_CHANGED, str(task.getEstimatedMinutes()),
					str(request.estimatedMinutes()), now);
			task.setEstimatedMinutes(request.estimatedMinutes());
			changes.add("estimate");
		}
		tasks.saveAndFlush(task);
		cache.projectChanged(task.getProjectId());

		boolean reassigned = !Objects.equals(previousAssignee, task.getAssigneeUserId());
		if (reassigned && task.getAssigneeUserId() != null) {
			notify(Kind.ASSIGNED, task, actor, previousAssignee, null, null, List.of());
		}
		if (reassigned && previousAssignee != null) {
			notify(Kind.UNASSIGNED, task, actor, previousAssignee, null, null, List.of());
		}
		if (previousStatus != task.getStatus()) {
			notify(Kind.STATUS_CHANGED, task, actor, null, previousStatus.name(), task.getStatus().name(), List.of());
		}
		if (!reassigned) { // a new assignee already hears about the task as a whole
			if (previousPriority != task.getPriority()) {
				notify(Kind.PRIORITY_CHANGED, task, actor, null, previousPriority.name(), task.getPriority().name(), List.of());
			}
			if (!changes.isEmpty()) {
				notify(Kind.UPDATED, task, actor, null, null, null, changes);
			}
		}
		return toResponse(loaded, actor);
	}

	/**
	 * Status only: the project's managers, or the assignee. Setting the current status changes nothing.
	 * READ_COMMITTED: see {@link TaskLocks}.
	 *
	 * @param overrideDependencies TRUE = also if the task still waits for others (managers only)
	 */
	@Transactional(isolation = Isolation.READ_COMMITTED)
	public TaskResponse changeStatus(long taskId, TaskStatus status, Boolean overrideDependencies, CurrentUser actor) {
		Loaded loaded = load(taskId, actor);
		Task task = loaded.task();
		if (!isAssigneeOrManager(loaded, actor)) {
			throw new ForbiddenException("Only the task's assignee or the project's managers can change its status.");
		}
		requireWritable(loaded);
		if (status != task.getStatus()) {
			Instant now = now();
			checkStatusChange(loaded, status, overrideDependencies, actor, now);
			String previous = task.getStatus().name();
			record(task, actor, TaskEventType.STATUS_CHANGED, previous, status.name(), now);
			task.setStatus(status, now);
			tasks.saveAndFlush(task);
			cache.projectChanged(task.getProjectId());
			notify(Kind.STATUS_CHANGED, task, actor, null, previous, status.name(), List.of());
		}
		return toResponse(loaded, actor);
	}

	/** Soft delete (managers only): the task disappears from every list but its rows are kept. */
	@Transactional
	public void delete(long taskId, CurrentUser actor) {
		Loaded loaded = load(taskId, actor);
		requireManager(loaded);
		requireWritable(loaded);
		Instant now = now();
		loaded.task().delete(now);
		record(loaded.task(), actor, TaskEventType.DELETED, null, null, now);
		cache.projectChanged(loaded.task().getProjectId());
	}

	/** The workflow rules, and that a task is not done while it waits for others, unless a manager says so. */
	private void checkStatusChange(Loaded loaded, TaskStatus next, Boolean overrideDependencies, CurrentUser actor,
			Instant now) {
		Task task = loaded.task();
		if (!task.getStatus().canBecome(next)) {
			throw new ConflictException(next == TaskStatus.DONE ? "A blocked task cannot be done. Unblock it first."
					: "A finished task cannot be blocked. Reopen it first.");
		}
		if (next != TaskStatus.DONE) {
			return;
		}
		locks.dependencies(task.getProjectId()); // nobody adds a dependency between this check and the end
		List<String> open = dependencies.findOpenPredecessorTitles(task.getId());
		if (open.isEmpty()) {
			return;
		}
		if (!Boolean.TRUE.equals(overrideDependencies)) {
			throw new WaitingForTasksException(open);
		}
		if (!loaded.project().canManage()) {
			throw new ForbiddenException("Only the project's managers can finish a task that still waits for others.");
		}
		record(task, actor, TaskEventType.DEPENDENCY_OVERRIDDEN, null, shorten(String.join(", ", open)), now);
	}

	/** The task if the caller may view its project; otherwise 404 for the task (existence is not revealed). */
	Loaded load(long taskId, CurrentUser actor) {
		Task task = tasks.findByIdAndDeletedAtIsNull(taskId).orElseThrow(() -> taskNotFound(taskId));
		try {
			return new Loaded(task, projects.requireView(task.getProjectId(), actor));
		} catch (NotFoundException e) {
			throw taskNotFound(taskId);
		}
	}

	static boolean isAssigneeOrManager(Loaded loaded, CurrentUser actor) {
		return loaded.project().canManage() || Objects.equals(loaded.task().getAssigneeUserId(), actor.id());
	}

	static void requireManager(Loaded loaded) {
		if (!loaded.project().canManage()) {
			throw new ForbiddenException("Only the project's owner, its managers or an administrator can do that.");
		}
	}

	static void requireWritable(Loaded loaded) {
		if (loaded.project().archived()) {
			throw new ConflictException("This task's project is archived. Restore the project before making changes.");
		}
	}

	/** The assignee, if any, must be an active user who is a member of the task's project. */
	void checkAssignee(long projectId, Long assigneeUserId) {
		if (assigneeUserId == null) {
			return;
		}
		boolean active = users.findById(assigneeUserId).map(UserSummary::active).orElse(false);
		if (!active || !projects.isMember(projectId, assigneeUserId)) {
			throw new BadRequestException("The assignee must be an active member of the task's project.");
		}
	}

	/** Published inside the transaction; {@link TaskEventSender} passes it on only after it commits. */
	void notify(Kind kind, Task task, CurrentUser actor, Long previousAssignee, String oldValue, String newValue,
			List<String> changes) {
		publisher.publishEvent(new TaskNotificationEvent(kind, task.getId(), task.getTitle(), actor.id(),
				task.getAssigneeUserId(), previousAssignee, task.getReporterUserId(), oldValue, newValue, changes));
	}

	/** COMMENTED or MENTIONED; {@code mentioned} hear that they are addressed. */
	void notifyAboutComment(Kind kind, Task task, CurrentUser actor, String text, List<Long> mentioned) {
		publisher.publishEvent(new TaskNotificationEvent(kind, task.getId(), task.getTitle(), actor.id(),
				task.getAssigneeUserId(), null, task.getReporterUserId(), null, text, List.of(), mentioned));
	}

	void record(Task task, CurrentUser actor, TaskEventType type, String oldValue, String newValue,
			Instant at) {
		events.save(new TaskEvent(task.getId(), actor.id(), type, oldValue, newValue, at));
	}

	private TaskResponse toResponse(Loaded loaded, CurrentUser actor) {
		return toResponses(List.of(loaded.task()), actor, Map.of(loaded.project().id(), loaded.project())).get(0);
	}

	/**
	 * Batch mapping: one project lookup (unless {@code knownProjects} is given) and one user lookup.
	 * Every task here belongs to a project the caller may view.
	 */
	List<TaskResponse> toResponses(List<Task> page, CurrentUser actor, Map<Long, ProjectRef> knownProjects) {
		if (page.isEmpty()) {
			return List.of();
		}
		Map<Long, ProjectRef> refs = knownProjects != null ? knownProjects
				: projects.viewable(page.stream().map(Task::getProjectId).distinct().toList(), actor);
		Set<Long> userIds = new HashSet<>();
		page.forEach(t -> {
			userIds.add(t.getReporterUserId());
			if (t.getAssigneeUserId() != null) {
				userIds.add(t.getAssigneeUserId());
			}
		});
		Map<Long, UserSummary> people = users.findByIds(userIds);
		Map<Long, Long> waiting = dependencies.countOpenPredecessors(page.stream().map(Task::getId).toList()).stream()
				.collect(Collectors.toMap(OpenPredecessors::getTaskId, OpenPredecessors::getTasks));
		Instant now = now();
		return page.stream().map(t -> {
			ProjectRef ref = refs.get(t.getProjectId());
			boolean writable = !ref.archived();
			boolean canChangeStatus = writable && isAssigneeOrManager(new Loaded(t, ref), actor);
			return new TaskResponse(t.getId(), new ProjectSummary(ref.id(), ref.name()), t.getTitle(),
					t.getDescription(), t.getStatus(), t.getPriority(), person(t.getAssigneeUserId(), people),
					person(t.getReporterUserId(), people), t.getDueAt(), t.isOverdue(now), t.getEstimatedMinutes(),
					t.getStatus() == TaskStatus.DONE ? 0 : waiting.getOrDefault(t.getId(), 0L), t.getRecurringTaskId(),
					t.getCompletedAt(), t.getCreatedAt(), t.getUpdatedAt(), t.getVersion(), ref.archived(),
					writable && ref.canManage(), canChangeStatus,
					canChangeStatus ? allowedStatuses(t.getStatus()) : List.of(), writable);
		}).toList();
	}

	private static List<TaskStatus> allowedStatuses(TaskStatus current) {
		return Stream.of(TaskStatus.values()).filter(next -> next != current && current.canBecome(next)).toList();
	}

	static PersonRef person(Long userId, Map<Long, UserSummary> people) {
		if (userId == null) {
			return null;
		}
		UserSummary user = people.get(userId);
		return new PersonRef(userId, user == null ? "Unknown user" : user.fullName());
	}

	/** Tasks without a due date sort after those with one, in either direction. */
	private static PageRequest dueDateNullsLast(PageRequest request) {
		Sort sort = Sort.by(request.getSort().stream()
				.map(o -> o.getProperty().equals("dueAt") ? o.nullsLast() : o)
				.toList());
		return request.withSort(sort);
	}

	private static long parseUserId(String value) {
		try {
			return Long.parseLong(value);
		} catch (NumberFormatException e) {
			throw new BadRequestException("assignee must be 'me', 'unassigned' or a user ID.");
		}
	}

	static NotFoundException taskNotFound(long taskId) {
		return new NotFoundException("Task " + taskId + " was not found.");
	}

	Instant now() {
		return Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
	}

	static Instant micros(Instant value) {
		return value == null ? null : value.truncatedTo(ChronoUnit.MICROS);
	}

	/** History values hold 255 characters. */
	static String shorten(String value) {
		return value.length() <= 255 ? value : value.substring(0, 254) + "…";
	}

	private static String str(Object value) {
		return value == null ? null : value.toString();
	}

	static String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value.trim();
	}
}
