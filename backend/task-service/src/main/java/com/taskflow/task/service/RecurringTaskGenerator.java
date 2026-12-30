package com.taskflow.task.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import com.taskflow.auth.api.UserDirectory;
import com.taskflow.auth.api.UserSummary;
import com.taskflow.common.cache.ProjectCache;
import com.taskflow.common.error.Exceptions.ServiceUnavailableException;
import com.taskflow.project.api.ProjectDirectory;
import com.taskflow.project.api.ProjectMembership;
import com.taskflow.task.api.TaskNotificationEvent;
import com.taskflow.task.api.TaskNotificationEvent.Kind;
import com.taskflow.task.entity.Recurrence;
import com.taskflow.task.entity.RecurringTask;
import com.taskflow.task.entity.Task;
import com.taskflow.task.entity.TaskEvent;
import com.taskflow.task.entity.TaskEventType;
import com.taskflow.task.repository.RecurringTaskRepository;
import com.taskflow.task.repository.RecurringTaskRepository.DueRule;
import com.taskflow.task.repository.TaskEventRepository;
import com.taskflow.task.repository.TaskRepository;

/**
 * Creates the tasks of the recurring rules. May run as often and on as many instances as you like: each rule is handled in
 * its own transaction that locks it, others skip a locked rule, and a unique key allows one task per rule and date.
 *
 * <ul>
 * <li>A task is due at the end of its date in the rule's time zone.</li>
 * <li>After an interruption of the service, dates that have passed are not all made up for: a task for today or later is
 * enough, and only without one the latest missed date still gets its task.</li>
 * <li>An assignee who is no longer an active member is left out; the task is created without one.</li>
 * <li>Rules of archived projects wait until the project is restored.</li>
 * </ul>
 */
@Service
public class RecurringTaskGenerator {

	private static final Logger log = LoggerFactory.getLogger(RecurringTaskGenerator.class);

	private final RecurringTaskRepository rules;
	private final TaskRepository tasks;
	private final TaskEventRepository events;
	private final TaskService taskService;
	private final ProjectDirectory projects;
	private final UserDirectory users;
	private final ApplicationEventPublisher publisher;
	private final ProjectCache cache;
	private final TransactionTemplate transactions;

	RecurringTaskGenerator(RecurringTaskRepository rules, TaskRepository tasks, TaskEventRepository events,
			TaskService taskService, ProjectDirectory projects, UserDirectory users, ApplicationEventPublisher publisher,
			ProjectCache cache, PlatformTransactionManager transactionManager) {
		this.rules = rules;
		this.tasks = tasks;
		this.events = events;
		this.taskService = taskService;
		this.projects = projects;
		this.users = users;
		this.publisher = publisher;
		this.cache = cache;
		this.transactions = new TransactionTemplate(transactionManager);
		// The lock is taken by the first query; what follows must see what the previous holder committed.
		this.transactions.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
	}

	/** Every rule that is due; returns how many tasks were created. */
	public int createDueTasks() {
		return create(rules.findDue(taskService.now(), null));
	}

	/** This rule, if it is due. A failure is logged and left to the next run of the job. */
	void createDueTasks(long ruleId) {
		try {
			create(rules.findDue(taskService.now(), ruleId));
		} catch (ServiceUnavailableException e) {
			log.warn("The first task of recurring rule {} is created later: another service is unavailable", ruleId);
		}
	}

	/** The other services are asked before any transaction starts, so no lock is held while waiting for them. */
	private int create(List<DueRule> due) {
		if (due.isEmpty()) {
			return 0;
		}
		Set<Long> live = projects.liveProjectIds(due.stream().map(DueRule::getProjectId).collect(Collectors.toSet()));
		List<DueRule> ready = due.stream().filter(r -> live.contains(r.getProjectId())).toList();
		Set<Long> assigneeIds = ready.stream().map(DueRule::getAssigneeUserId).filter(Objects::nonNull)
				.collect(Collectors.toSet());
		Map<Long, UserSummary> people = assigneeIds.isEmpty() ? Map.of() : users.findByIds(assigneeIds);
		Set<Member> members = assigneeIds.isEmpty() ? Set.of()
				: projects.memberships(live).stream().map(Member::of)
						.filter(m -> people.containsKey(m.userId()) && people.get(m.userId()).active())
						.collect(Collectors.toSet());
		int created = 0;
		for (DueRule rule : ready) {
			try {
				created += transactions.execute(status -> create(rule.getId(), members));
			} catch (DataIntegrityViolationException e) {
				log.info("Recurring rule {}: another instance created the task first", rule.getId());
			} catch (RuntimeException e) {
				log.warn("Recurring rule {} failed; the next run tries again", rule.getId(), e);
			}
		}
		if (created > 0) {
			log.info("Created {} recurring task(s)", created);
		}
		return created;
	}

	private record Member(long projectId, long userId) {
		static Member of(ProjectMembership m) {
			return new Member(m.projectId(), m.userId());
		}
	}

	private int create(long ruleId, Set<Member> members) {
		Instant now = taskService.now();
		RecurringTask rule = rules.findUnlockedForUpdate(ruleId).orElse(null);
		if (rule == null || rule.getNextRunAt() == null || rule.getNextRunAt().isAfter(now)) {
			return 0; // another instance has it, or somebody paused or changed it meanwhile
		}
		LocalDate today = LocalDate.ofInstant(now, rule.zone());
		LocalDate until = today.plusDays(rule.getCreateDaysBefore());
		List<LocalDate> dates = datesToCreate(rule.recurrence(), rule.getNextDate(), today, until);
		boolean assign = rule.getAssigneeUserId() != null
				&& members.contains(new Member(rule.getProjectId(), rule.getAssigneeUserId()));
		for (LocalDate date : dates) {
			Task task = Task.occurrence(rule, date, now);
			task.setAssigneeUserId(assign ? rule.getAssigneeUserId() : null);
			task.setDueAt(date.atTime(LocalTime.of(23, 59, 59)).atZone(rule.zone()).toInstant());
			tasks.saveAndFlush(task);
			events.save(new TaskEvent(task.getId(), rule.getCreatedByUserId(), TaskEventType.CREATED, null, null, now));
			if (assign) {
				publisher.publishEvent(new TaskNotificationEvent(Kind.ASSIGNED, task.getId(), task.getTitle(),
						rule.getCreatedByUserId(), task.getAssigneeUserId(), null, task.getReporterUserId(), null, null,
						List.of()));
			}
		}
		rule.continueFrom(until.plusDays(1));
		cache.projectChanged(rule.getProjectId());
		return dates.size();
	}

	/** The dates from {@code next} to {@code until} that get a task: those from today on, or else the latest one before. */
	static List<LocalDate> datesToCreate(Recurrence recurrence, LocalDate next, LocalDate today, LocalDate until) {
		List<LocalDate> dates = new ArrayList<>();
		LocalDate latestMissed = null;
		Optional<LocalDate> date = recurrence.onOrAfter(next);
		while (date.isPresent() && !date.get().isAfter(until)) {
			if (date.get().isBefore(today)) {
				latestMissed = date.get();
			} else {
				dates.add(date.get());
			}
			date = recurrence.onOrAfter(date.get().plusDays(1));
		}
		return dates.isEmpty() && latestMissed != null ? List.of(latestMissed) : dates;
	}
}
