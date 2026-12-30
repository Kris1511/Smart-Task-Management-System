package com.taskflow.task.service;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.taskflow.auth.api.UserDirectory;
import com.taskflow.auth.api.UserSummary;
import com.taskflow.common.cache.ProjectCache;
import com.taskflow.common.error.Exceptions.BadRequestException;
import com.taskflow.common.error.Exceptions.ConflictException;
import com.taskflow.common.error.Exceptions.NotFoundException;
import com.taskflow.common.security.CurrentUser;
import com.taskflow.task.dto.TaskDtos.TaskDependencies;
import com.taskflow.task.dto.TaskDtos.TaskLink;
import com.taskflow.task.entity.Task;
import com.taskflow.task.entity.TaskDependency;
import com.taskflow.task.entity.TaskEventType;
import com.taskflow.task.entity.TaskStatus;
import com.taskflow.task.repository.TaskDependencyRepository;
import com.taskflow.task.repository.TaskRepository;
import com.taskflow.task.service.TaskService.Loaded;

import jakarta.persistence.EntityManager;

/**
 * Which task waits for which (finish-to-start), within one project and without circles. Everybody who sees the task sees
 * them; the project's managers change them. That a waiting task is not finished is checked by {@link TaskService}.
 */
@Service
public class TaskDependencyService {

	static final int MAX_PREDECESSORS = 50;

	private final TaskService taskService;
	private final TaskRepository tasks;
	private final TaskDependencyRepository dependencies;
	private final TaskLocks locks;
	private final UserDirectory users;
	private final ProjectCache cache;
	private final EntityManager entityManager;

	TaskDependencyService(TaskService taskService, TaskRepository tasks, TaskDependencyRepository dependencies,
			TaskLocks locks, UserDirectory users, ProjectCache cache, EntityManager entityManager) {
		this.taskService = taskService;
		this.tasks = tasks;
		this.dependencies = dependencies;
		this.locks = locks;
		this.users = users;
		this.cache = cache;
		this.entityManager = entityManager;
	}

	@Transactional(readOnly = true)
	public TaskDependencies get(long taskId, CurrentUser actor) {
		taskService.load(taskId, actor);
		return read(taskId);
	}

	/**
	 * From now on the task waits for {@code predecessorId}. One change at a time per project: two people who add one half
	 * of a circle each at the same moment would otherwise both succeed. READ_COMMITTED: see {@link TaskLocks}.
	 */
	@Transactional(isolation = Isolation.READ_COMMITTED)
	public TaskDependencies add(long taskId, long predecessorId, CurrentUser actor) {
		Loaded loaded = taskService.load(taskId, actor);
		TaskService.requireManager(loaded);
		TaskService.requireWritable(loaded);
		Task task = loaded.task();
		if (taskId == predecessorId) {
			throw new BadRequestException("A task cannot wait for itself.");
		}
		locks.dependencies(task.getProjectId());
		entityManager.refresh(task); // it may have been finished or deleted while this waited for the lock
		if (task.isDeleted()) {
			throw TaskService.taskNotFound(taskId);
		}
		if (task.getStatus() == TaskStatus.DONE) {
			throw new ConflictException("This task is already done. Reopen it before it waits for another one.");
		}
		Task predecessor = tasks.findByIdAndDeletedAtIsNull(predecessorId)
				.filter(p -> p.getProjectId() == task.getProjectId())
				.orElseThrow(() -> new BadRequestException("Choose a task of the same project."));
		Map<Long, Set<Long>> waitsFor = dependencies.findLinks(task.getProjectId()).stream()
				.collect(Collectors.groupingBy(TaskDependencyRepository.Link::getSuccessorTaskId,
						Collectors.mapping(TaskDependencyRepository.Link::getPredecessorTaskId, Collectors.toSet())));
		Set<Long> current = waitsFor.getOrDefault(taskId, Set.of());
		if (current.contains(predecessorId)) {
			throw new ConflictException("This task already waits for “" + predecessor.getTitle() + "”.");
		}
		if (current.size() >= MAX_PREDECESSORS) {
			throw new BadRequestException("A task can wait for at most " + MAX_PREDECESSORS + " others.");
		}
		if (reaches(predecessorId, taskId, waitsFor)) {
			throw new ConflictException("“" + predecessor.getTitle()
					+ "” already waits for this task, directly or through others. They would wait for each other forever.");
		}
		dependencies.save(new TaskDependency(predecessorId, taskId, actor.id(), taskService.now()));
		taskService.record(task, actor, TaskEventType.DEPENDENCY_ADDED, null, predecessor.getTitle(), taskService.now());
		cache.projectChanged(task.getProjectId());
		return read(taskId);
	}

	@Transactional(isolation = Isolation.READ_COMMITTED)
	public void remove(long taskId, long predecessorId, CurrentUser actor) {
		Loaded loaded = taskService.load(taskId, actor);
		TaskService.requireManager(loaded);
		TaskService.requireWritable(loaded);
		Task task = loaded.task();
		locks.dependencies(task.getProjectId());
		TaskDependency dependency = dependencies.findByPredecessorTaskIdAndSuccessorTaskId(predecessorId, taskId)
				.orElseThrow(() -> new NotFoundException("This task does not wait for task " + predecessorId + "."));
		dependencies.delete(dependency);
		String title = tasks.findById(predecessorId).map(Task::getTitle).orElse("Task " + predecessorId);
		taskService.record(task, actor, TaskEventType.DEPENDENCY_REMOVED, title, null, taskService.now());
		cache.projectChanged(task.getProjectId());
	}

	/** Whether {@code from} waits for {@code to}, directly or through others. */
	static boolean reaches(long from, long to, Map<Long, Set<Long>> waitsFor) {
		Set<Long> seen = new HashSet<>(Set.of(from));
		Deque<Long> open = new ArrayDeque<>(seen);
		while (!open.isEmpty()) {
			for (long next : waitsFor.getOrDefault(open.pop(), Set.of())) {
				if (next == to) {
					return true;
				}
				if (seen.add(next)) {
					open.push(next);
				}
			}
		}
		return false;
	}

	private TaskDependencies read(long taskId) {
		List<Task> predecessors = dependencies.findPredecessors(taskId);
		List<Task> successors = dependencies.findSuccessors(taskId);
		Map<Long, UserSummary> people = users.findByIds(Stream.concat(predecessors.stream(), successors.stream())
				.map(Task::getAssigneeUserId).filter(Objects::nonNull).collect(Collectors.toSet()));
		return new TaskDependencies(links(predecessors, people), links(successors, people));
	}

	private static List<TaskLink> links(List<Task> tasks, Map<Long, UserSummary> people) {
		return tasks.stream().map(t -> new TaskLink(t.getId(), t.getTitle(), t.getStatus(),
				TaskService.person(t.getAssigneeUserId(), people), t.getDueAt())).toList();
	}
}
