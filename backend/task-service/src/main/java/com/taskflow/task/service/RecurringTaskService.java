package com.taskflow.task.service;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.taskflow.auth.api.UserDirectory;
import com.taskflow.auth.api.UserSummary;
import com.taskflow.common.error.Exceptions.BadRequestException;
import com.taskflow.common.error.Exceptions.ConflictException;
import com.taskflow.common.error.Exceptions.ForbiddenException;
import com.taskflow.common.error.Exceptions.NotFoundException;
import com.taskflow.common.security.CurrentUser;
import com.taskflow.common.web.PageQuery;
import com.taskflow.common.web.PageResponse;
import com.taskflow.project.api.ProjectDirectory;
import com.taskflow.project.api.ProjectRef;
import com.taskflow.task.dto.RecurringTaskDtos.RecurringTaskRequest;
import com.taskflow.task.dto.RecurringTaskDtos.RecurringTaskResponse;
import com.taskflow.task.dto.TaskDtos.ProjectSummary;
import com.taskflow.task.entity.Recurrence;
import com.taskflow.task.entity.RecurringTask;
import com.taskflow.task.entity.RecurringTaskStatus;
import com.taskflow.task.entity.TaskPriority;
import com.taskflow.task.repository.RecurringTaskRepository;

/**
 * Recurring rules. Everybody in the project sees them; its managers change them. A change affects only tasks that are
 * created afterwards. {@link RecurringTaskGenerator} creates the tasks.
 *
 * <p>Each change is saved first; then a task that is due at once is created in the same request, so nobody has to wait for
 * the next run of the job. If that fails, the job does it.
 */
@Service
public class RecurringTaskService {

	private static final Sort BY_TITLE = Sort.by("title");

	private final RecurringTaskRepository rules;
	private final RecurringTaskGenerator generator;
	private final TaskService taskService;
	private final ProjectDirectory projects;
	private final UserDirectory users;
	private final TransactionTemplate transactions;

	RecurringTaskService(RecurringTaskRepository rules, RecurringTaskGenerator generator, TaskService taskService,
			ProjectDirectory projects, UserDirectory users, TransactionTemplate transactions) {
		this.rules = rules;
		this.generator = generator;
		this.taskService = taskService;
		this.projects = projects;
		this.users = users;
		this.transactions = transactions;
	}

	/** In the live projects the caller can view, or in one project, which may be archived (404 if not visible). */
	public PageResponse<RecurringTaskResponse> list(Long projectId, boolean includeEnded, int page, int size,
			CurrentUser actor) {
		PageRequest request = PageQuery.of(page, size, null, Map.of(), BY_TITLE);
		Collection<Long> projectIds = projectId != null ? List.of(projects.requireView(projectId, actor).id())
				: projects.visibleLiveProjectIds(actor);
		if (projectIds.isEmpty()) {
			return new PageResponse<>(List.of(), page, size, 0, 0);
		}
		Page<RecurringTask> found = rules.search(projectIds, includeEnded, request);
		return new PageResponse<>(toResponses(found.getContent(), actor), found.getNumber(), found.getSize(),
				found.getTotalElements(), found.getTotalPages());
	}

	public RecurringTaskResponse get(long id, CurrentUser actor) {
		RecurringTask rule = rules.findById(id).orElseThrow(() -> notFound(id));
		return toResponse(rule, requireView(rule, actor));
	}

	public RecurringTaskResponse create(RecurringTaskRequest request, CurrentUser actor) {
		if (request.projectId() == null) {
			throw invalid("projectId", "Choose a project.");
		}
		ProjectRef project = projects.requireManage(request.projectId(), actor);
		RecurringTask rule = new RecurringTask(project.id(), actor.id());
		apply(request, rule);
		LocalDate today = today(rule);
		if (request.startDate().isBefore(today)) {
			throw invalid("startDate", "The start date cannot be in the past.");
		}
		rule.continueFrom(today);
		long id = transactions.execute(status -> rules.saveAndFlush(rule).getId());
		generator.createDueTasks(id);
		return get(id, actor);
	}

	/** Dates before today and dates that already have a task stay as they are, whatever the new schedule says. */
	public RecurringTaskResponse update(long id, RecurringTaskRequest request, CurrentUser actor) {
		return change(id, actor, rule -> {
			if (request.version() != null && request.version() != rule.getVersion()) {
				throw new ConflictException("This rule was changed by someone else. Reload it and make your changes again.");
			}
			apply(request, rule);
			if (rule.getStatus() == RecurringTaskStatus.ACTIVE) {
				continueRule(rule);
			}
		});
	}

	public RecurringTaskResponse pause(long id, CurrentUser actor) {
		return change(id, actor, RecurringTask::pause);
	}

	/** Continues with the next date from today on; what was missed during the pause is not made up for. */
	public RecurringTaskResponse resume(long id, CurrentUser actor) {
		return change(id, actor, rule -> {
			if (rule.getStatus() == RecurringTaskStatus.PAUSED) {
				continueRule(rule);
			}
		});
	}

	/** For good. The rule and the tasks it created stay. */
	public RecurringTaskResponse end(long id, CurrentUser actor) {
		return change(id, actor, RecurringTask::end);
	}

	private RecurringTaskResponse change(long id, CurrentUser actor, Consumer<RecurringTask> change) {
		transactions.executeWithoutResult(status -> {
			RecurringTask rule = rules.findById(id).orElseThrow(() -> notFound(id));
			ProjectRef project = requireView(rule, actor);
			if (!project.canManage()) {
				throw new ForbiddenException("Only the project's owner, its managers or an administrator can do that.");
			}
			if (project.archived()) {
				throw new ConflictException("This project is archived. Restore it before making changes.");
			}
			if (rule.getStatus() == RecurringTaskStatus.ENDED) {
				throw new ConflictException("This rule has ended. Create a new one instead.");
			}
			change.accept(rule);
			rules.saveAndFlush(rule);
		});
		generator.createDueTasks(id);
		return get(id, actor);
	}

	private void continueRule(RecurringTask rule) {
		LocalDate from = today(rule);
		LocalDate last = rules.findLastOccurrence(rule.getId());
		if (last != null && !last.isBefore(from)) {
			from = last.plusDays(1);
		}
		rule.continueFrom(from);
		if (rule.getStatus() == RecurringTaskStatus.ENDED) {
			throw invalid("endDate", "No date is left before the end date.");
		}
	}

	private void apply(RecurringTaskRequest input, RecurringTask rule) {
		ZoneId zone = zone(input.timeZone());
		if (input.endDate() != null && input.endDate().isBefore(input.startDate())) {
			throw invalid("endDate", "The end date cannot be before the start date.");
		}
		if (!Objects.equals(input.assigneeUserId(), rule.getAssigneeUserId())) {
			taskService.checkAssignee(rule.getProjectId(), input.assigneeUserId());
		}
		rule.setContent(input.title().trim(), TaskService.blankToNull(input.description()), input.assigneeUserId(),
				input.priority() == null ? TaskPriority.MEDIUM : input.priority(), input.estimatedMinutes());
		rule.setSchedule(new Recurrence(input.frequency(), input.interval() == null ? 1 : input.interval(),
				input.startDate(), input.endDate()), zone,
				input.createDaysBefore() == null ? 0 : input.createDaysBefore());
	}

	private LocalDate today(RecurringTask rule) {
		return LocalDate.ofInstant(taskService.now(), rule.zone());
	}

	/** Only named zones: a fixed offset such as "+05:30" would ignore summer time. */
	private static ZoneId zone(String name) {
		try {
			ZoneId zone = ZoneId.of(name.trim());
			if (ZoneId.getAvailableZoneIds().contains(zone.getId())) {
				return zone;
			}
		} catch (DateTimeException e) {
			// answered below
		}
		throw invalid("timeZone", "The time zone must be an IANA name such as Europe/London.");
	}

	private static RuntimeException invalid(String field, String message) {
		return new BadRequestException(message).withFieldError(field, message);
	}

	private ProjectRef requireView(RecurringTask rule, CurrentUser actor) {
		try {
			return projects.requireView(rule.getProjectId(), actor);
		} catch (NotFoundException e) {
			throw notFound(rule.getId());
		}
	}

	private static NotFoundException notFound(long id) {
		return new NotFoundException("Recurring task " + id + " was not found.");
	}

	private List<RecurringTaskResponse> toResponses(List<RecurringTask> found, CurrentUser actor) {
		Map<Long, ProjectRef> refs = projects.viewable(found.stream().map(RecurringTask::getProjectId).distinct().toList(),
				actor);
		Map<Long, UserSummary> people = people(found);
		return found.stream().map(rule -> toResponse(rule, refs.get(rule.getProjectId()), people)).toList();
	}

	private RecurringTaskResponse toResponse(RecurringTask rule, ProjectRef project) {
		return toResponse(rule, project, people(List.of(rule)));
	}

	private Map<Long, UserSummary> people(List<RecurringTask> found) {
		return users.findByIds(found.stream().flatMap(r -> Stream.of(r.getAssigneeUserId(), r.getCreatedByUserId()))
				.filter(Objects::nonNull).collect(Collectors.toSet()));
	}

	private static RecurringTaskResponse toResponse(RecurringTask r, ProjectRef project, Map<Long, UserSummary> people) {
		Recurrence schedule = r.recurrence();
		return new RecurringTaskResponse(r.getId(), new ProjectSummary(project.id(), project.name()), r.getTitle(),
				r.getDescription(), TaskService.person(r.getAssigneeUserId(), people), r.getPriority(),
				r.getEstimatedMinutes(), schedule.frequency(), schedule.interval(), schedule.start(), schedule.end(),
				r.zone().getId(), r.getCreateDaysBefore(), r.getStatus(), r.getNextDate(), r.getNextRunAt(),
				TaskService.person(r.getCreatedByUserId(), people), r.getVersion(),
				project.canManage() && !project.archived() && r.getStatus() != RecurringTaskStatus.ENDED);
	}
}
