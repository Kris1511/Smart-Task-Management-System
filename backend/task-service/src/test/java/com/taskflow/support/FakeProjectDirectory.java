package com.taskflow.support;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Primary;

import com.taskflow.common.cache.ProjectCache;
import com.taskflow.common.error.Exceptions.ConflictException;
import com.taskflow.common.error.Exceptions.ForbiddenException;
import com.taskflow.common.error.Exceptions.NotFoundException;
import com.taskflow.common.error.Exceptions.ServiceUnavailableException;
import com.taskflow.common.security.CurrentUser;
import com.taskflow.common.security.Role;
import com.taskflow.project.api.ProjectDirectory;
import com.taskflow.project.api.ProjectInfo;
import com.taskflow.project.api.ProjectMembership;
import com.taskflow.project.api.ProjectRef;

/**
 * In-memory stand-in for the project service. {@link FakeProjectDirectoryTest} holds it to the same contract as the
 * real one ({@link com.taskflow.testsupport.ProjectDirectoryContract}).
 */
@Primary
public class FakeProjectDirectory implements ProjectDirectory {

	/** Shared by all contexts in the JVM: they share one database, so an ID must never mean two projects. */
	private static final AtomicLong NEXT_ID = new AtomicLong(1000);

	private static final class FakeProject {
		private final ProjectInfo info;
		private final Map<Long, String> roles = new ConcurrentHashMap<>();
		private volatile boolean archived;

		private FakeProject(ProjectInfo info) {
			this.info = info;
		}
	}

	private final Map<Long, FakeProject> projects = new ConcurrentHashMap<>();
	private volatile boolean reachable = true;
	private Consumer<Long> projectChanged = projectId -> {
	};

	/** Like the real project service, which marks a project as changed when its members or its state change. */
	@Autowired
	void setCache(ProjectCache cache) {
		projectChanged = cache::projectChanged;
	}

	public long create(long ownerUserId, String name, String status, LocalDate start, LocalDate end) {
		FakeProject project = new FakeProject(new ProjectInfo(NEXT_ID.incrementAndGet(), name, status, start, end));
		project.roles.put(ownerUserId, "OWNER");
		projects.put(project.info.id(), project);
		return project.info.id();
	}

	public void setMember(long projectId, long userId, String projectRole) {
		projects.get(projectId).roles.put(userId, projectRole);
		projectChanged.accept(projectId);
	}

	public void removeMember(long projectId, long userId) {
		removeMemberUnreported(projectId, userId);
		projectChanged.accept(projectId);
	}

	/** As if Redis had been unavailable to the project service: the project is not marked as changed. */
	public void removeMemberUnreported(long projectId, long userId) {
		projects.get(projectId).roles.remove(userId);
	}

	public void archive(long projectId) {
		projects.get(projectId).archived = true;
		projectChanged.accept(projectId);
	}

	/** {@code false} = behave as if the project service were down. Reset it in a {@code finally}. */
	public void setReachable(boolean reachable) {
		this.reachable = reachable;
	}

	private Map<Long, FakeProject> all() {
		if (!reachable) {
			throw new ServiceUnavailableException();
		}
		return projects;
	}

	private static boolean visible(FakeProject project, CurrentUser actor) {
		return actor.isAdmin() || project.roles.containsKey(actor.id());
	}

	private static ProjectRef ref(FakeProject project, CurrentUser actor) {
		String role = project.roles.get(actor.id());
		boolean canManage = actor.isAdmin()
				|| (actor.role() == Role.PROJECT_MANAGER && ("OWNER".equals(role) || "MANAGER".equals(role)));
		return new ProjectRef(project.info.id(), project.info.name(), project.archived, canManage);
	}

	private Stream<FakeProject> among(Collection<Long> projectIds) {
		return projectIds.isEmpty() ? Stream.empty() : projectIds.stream().distinct().filter(all()::containsKey).map(projects::get);
	}

	@Override
	public ProjectRef requireView(long projectId, CurrentUser actor) {
		FakeProject project = all().get(projectId);
		if (project == null || !visible(project, actor)) {
			throw new NotFoundException("Project " + projectId + " was not found.");
		}
		return ref(project, actor);
	}

	@Override
	public ProjectRef requireManage(long projectId, CurrentUser actor) {
		ProjectRef ref = requireView(projectId, actor);
		if (!ref.canManage()) {
			throw new ForbiddenException("Only the project's owner, its managers or an administrator can do that.");
		}
		if (ref.archived()) {
			throw new ConflictException("This project is archived. Restore it before making changes.");
		}
		return ref;
	}

	@Override
	public Set<Long> visibleLiveProjectIds(CurrentUser actor) {
		return visibleLiveProjects(actor).stream().map(ProjectInfo::id).collect(Collectors.toSet());
	}

	@Override
	public List<ProjectInfo> visibleLiveProjects(CurrentUser actor) {
		return all().values().stream().filter(p -> !p.archived && visible(p, actor)).map(p -> p.info).toList();
	}

	@Override
	public Map<Long, ProjectRef> viewable(Collection<Long> projectIds, CurrentUser actor) {
		return among(projectIds).filter(p -> visible(p, actor)).map(p -> ref(p, actor))
				.collect(Collectors.toMap(ProjectRef::id, Function.identity()));
	}

	@Override
	public boolean isMember(long projectId, long userId) {
		FakeProject project = all().get(projectId);
		return project != null && project.roles.containsKey(userId);
	}

	@Override
	public Set<Long> liveProjectIds(Collection<Long> projectIds) {
		return among(projectIds).filter(p -> !p.archived).map(p -> p.info.id()).collect(Collectors.toSet());
	}

	@Override
	public List<ProjectMembership> memberships(Collection<Long> projectIds) {
		return among(projectIds).flatMap(p -> p.roles.entrySet().stream()
				.map(e -> new ProjectMembership(p.info.id(), e.getKey(), e.getValue()))).toList();
	}

	@Override
	public Set<Long> memberUserIds(Collection<Long> projectIds) {
		return memberships(projectIds).stream().map(ProjectMembership::userId).collect(Collectors.toSet());
	}
}
