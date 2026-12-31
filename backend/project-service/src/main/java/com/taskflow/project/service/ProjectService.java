package com.taskflow.project.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.taskflow.auth.api.UserDirectory;
import com.taskflow.auth.api.UserSummary;
import com.taskflow.common.audit.AuditAction;
import com.taskflow.common.audit.AuditTrail;
import com.taskflow.common.audit.AuditTrail.Subject;
import com.taskflow.common.cache.CacheProperties;
import com.taskflow.common.cache.ProjectCache;
import com.taskflow.common.error.Exceptions.BadRequestException;
import com.taskflow.common.error.Exceptions.ConflictException;
import com.taskflow.common.error.Exceptions.ForbiddenException;
import com.taskflow.common.security.CurrentUser;
import com.taskflow.common.security.Role;
import com.taskflow.common.web.PageQuery;
import com.taskflow.common.web.PageResponse;
import com.taskflow.project.dto.ProjectDtos.CreateProjectRequest;
import com.taskflow.project.dto.ProjectDtos.PersonRef;
import com.taskflow.project.dto.ProjectDtos.ProjectResponse;
import com.taskflow.project.dto.ProjectDtos.UpdateProjectRequest;
import com.taskflow.project.entity.Project;
import com.taskflow.project.entity.ProjectMember;
import com.taskflow.project.entity.ProjectRole;
import com.taskflow.project.entity.ProjectStatus;
import com.taskflow.project.repository.ProjectMemberRepository;
import com.taskflow.project.repository.ProjectRepository;
import com.taskflow.project.service.ProjectAccess.Access;

/** Project create / list / view / edit / archive / restore (FR-03). Access rules live in {@link ProjectAccess}. */
@Service
public class ProjectService {

	private static final Set<String> SORTABLE = Set.of("name", "status", "startDate", "endDate", "createdAt", "updatedAt");
	private static final Sort DEFAULT_SORT = Sort.by(Sort.Direction.DESC, "updatedAt");

	private final ProjectRepository projects;
	private final ProjectMemberRepository members;
	private final ProjectAccess access;
	private final UserDirectory directory;
	private final ProjectCache cache;
	private final CacheProperties ttl;
	private final AuditTrail audit;
	private final Clock clock;

	/** The part of a project's summary that takes a count and a question to the auth service; the same for every viewer. */
	record Details(String ownerName, long memberCount) {
	}

	public ProjectService(ProjectRepository projects, ProjectMemberRepository members, ProjectAccess access,
			UserDirectory directory, ProjectCache cache, CacheProperties ttl, AuditTrail audit, Clock clock) {
		this.projects = projects;
		this.members = members;
		this.access = access;
		this.directory = directory;
		this.cache = cache;
		this.ttl = ttl;
		this.audit = audit;
		this.clock = clock;
	}

	/** The creator becomes the owner and first member. */
	@Transactional
	public ProjectResponse create(CreateProjectRequest request, CurrentUser actor) {
		if (!actor.hasAnyRole(Role.ADMIN, Role.PROJECT_MANAGER)) {
			throw new ForbiddenException("Only project managers and administrators can create projects.");
		}
		checkDates(request.startDate(), request.endDate());
		Project project = new Project(request.name().trim(), actor.id(),
				request.status() == null ? ProjectStatus.ACTIVE : request.status());
		project.setDescription(blankToNull(request.description()));
		project.setDates(request.startDate(), request.endDate());
		projects.saveAndFlush(project);
		audit.record(AuditAction.PROJECT_CREATED, actor.id(), Subject.project(project.getId(), project.getName()));
		ProjectMember owner = members.save(new ProjectMember(project.getId(), actor.id(), ProjectRole.OWNER, now()));
		return toResponses(List.of(project), actor, Map.of(project.getId(), owner), this::loadDetails).get(0);
	}

	/**
	 * Administrators see every project; everyone else only projects they are a member of.
	 * READ_COMMITTED: see {@link #cachedDetails}.
	 */
	@Transactional(readOnly = true, isolation = Isolation.READ_COMMITTED)
	public PageResponse<ProjectResponse> search(String query, ProjectStatus status, boolean archived, int page, int size,
			String sort, CurrentUser actor) {
		Page<Project> result = projects.search(PageQuery.likePattern(query), status, archived,
				actor.isAdmin() ? null : actor.id(), PageQuery.of(page, size, sort, SORTABLE, DEFAULT_SORT));
		List<Long> ids = result.getContent().stream().map(Project::getId).toList();
		Map<Long, ProjectMember> mine = ids.isEmpty() ? Map.of()
				: members.findByUserIdAndProjectIdIn(actor.id(), ids).stream()
						.collect(Collectors.toMap(ProjectMember::getProjectId, Function.identity()));
		List<ProjectResponse> content = toResponses(result.getContent(), actor, mine, this::cachedDetails);
		return new PageResponse<>(content, result.getNumber(), result.getSize(), result.getTotalElements(),
				result.getTotalPages());
	}

	@Transactional(readOnly = true, isolation = Isolation.READ_COMMITTED)
	public ProjectResponse get(long projectId, CurrentUser actor) {
		return toResponse(access.view(projectId, actor), actor, this::cachedDetails);
	}

	@Transactional
	public ProjectResponse update(long projectId, UpdateProjectRequest request, CurrentUser actor) {
		Access granted = access.manage(projectId, actor, false);
		checkDates(request.startDate(), request.endDate());
		Project project = granted.project();
		if (request.version() != null && request.version() != project.getVersion()) {
			throw new ConflictException("This project was changed by someone else. Reload it and make your changes again.");
		}
		ProjectChanges changes = new ProjectChanges(project);
		project.setName(request.name().trim());
		project.setDescription(blankToNull(request.description()));
		project.setStatus(request.status());
		project.setDates(request.startDate(), request.endDate());
		projects.saveAndFlush(project);
		changes.record(audit, actor.id());
		cache.projectChanged(projectId);
		return toResponse(granted, actor, this::loadDetails);
	}

	/** Soft delete: the project and its members are kept and can be restored. Idempotent. */
	@Transactional
	public void archive(long projectId, CurrentUser actor) {
		Project project = access.manage(projectId, actor, true).project();
		if (!project.isArchived()) {
			audit.record(AuditAction.PROJECT_ARCHIVED, actor.id(), Subject.project(projectId, project.getName()));
		}
		project.archive(now());
		cache.projectChanged(projectId);
	}

	@Transactional
	public ProjectResponse restore(long projectId, CurrentUser actor) {
		Access granted = access.manage(projectId, actor, true);
		Project project = granted.project();
		if (project.isArchived()) {
			audit.record(AuditAction.PROJECT_RESTORED, actor.id(), Subject.project(projectId, project.getName()));
		}
		project.restore();
		projects.saveAndFlush(project);
		cache.projectChanged(projectId);
		return toResponse(granted, actor, this::loadDetails);
	}

	private ProjectResponse toResponse(Access granted, CurrentUser actor,
			Function<List<Project>, Map<Long, Details>> details) {
		Map<Long, ProjectMember> mine = granted.membership() == null ? Map.of()
				: Map.of(granted.project().getId(), granted.membership());
		return toResponses(List.of(granted.project()), actor, mine, details).get(0);
	}

	/** One query for the member counts and one directory lookup for the owners' names. */
	private Map<Long, Details> loadDetails(List<Project> page) {
		Map<Long, Long> counts = members.countByProjectIds(page.stream().map(Project::getId).toList()).stream()
				.collect(Collectors.toMap(c -> c.getProjectId(), c -> c.getMembers()));
		Map<Long, UserSummary> owners = directory.findByIds(page.stream().map(Project::getOwnerUserId).distinct().toList());
		return page.stream().collect(Collectors.toMap(Project::getId, p -> {
			UserSummary owner = owners.get(p.getOwnerUserId());
			return new Details(owner == null ? "Unknown user" : owner.fullName(), counts.getOrDefault(p.getId(), 0L));
		}));
	}

	/**
	 * For reads only; a write answers from the database. The caller's transaction has already queried, so it must be
	 * READ_COMMITTED: with MySQL's default, a count from before somebody's change could be stored as the one after it.
	 */
	private Map<Long, Details> cachedDetails(List<Project> page) {
		Map<Long, Project> byId = page.stream().collect(Collectors.toMap(Project::getId, Function.identity()));
		return cache.getEach(id -> "project:" + id, ttl.projectTtl(), byId.keySet(), Details.class,
				missing -> loadDetails(missing.stream().map(byId::get).toList()));
	}

	/** The project and the caller's rights always come from the database; only {@code details} may be cached. */
	private List<ProjectResponse> toResponses(List<Project> page, CurrentUser actor, Map<Long, ProjectMember> mine,
			Function<List<Project>, Map<Long, Details>> details) {
		if (page.isEmpty()) {
			return List.of();
		}
		Map<Long, Details> detailsById = details.apply(page);
		return page.stream().map(p -> {
			ProjectMember membership = mine.get(p.getId());
			ProjectRole myRole = membership == null ? null : membership.getProjectRole();
			Details d = detailsById.get(p.getId());
			return new ProjectResponse(p.getId(), p.getName(), p.getDescription(), p.getStatus(), p.getStartDate(),
					p.getEndDate(),
					new PersonRef(p.getOwnerUserId(), d.ownerName()), d.memberCount(), myRole, ProjectAccess.canManage(actor, myRole), p.isArchived(),
					p.getDeletedAt(), p.getCreatedAt(), p.getUpdatedAt(), p.getVersion());
		}).toList();
	}

	private static void checkDates(LocalDate start, LocalDate end) {
		if (start != null && end != null && end.isBefore(start)) {
			throw new BadRequestException("The end date cannot be before the start date.");
		}
	}

	private Instant now() {
		return Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
	}

	static String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value.trim();
	}
}
