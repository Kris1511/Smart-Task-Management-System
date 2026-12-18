package com.taskflow.project.service;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.taskflow.common.security.CurrentUser;
import com.taskflow.project.api.ProjectDirectory;
import com.taskflow.project.api.ProjectInfo;
import com.taskflow.project.api.ProjectMembership;
import com.taskflow.project.api.ProjectRef;
import com.taskflow.project.entity.Project;
import com.taskflow.project.entity.ProjectMember;
import com.taskflow.project.entity.ProjectStatus;
import com.taskflow.project.repository.ProjectMemberRepository;
import com.taskflow.project.repository.ProjectRepository;
import com.taskflow.project.service.ProjectAccess.Access;

@Service
@Transactional(readOnly = true)
public class ProjectDirectoryService implements ProjectDirectory {

	private final ProjectRepository projects;
	private final ProjectMemberRepository members;
	private final ProjectAccess access;

	public ProjectDirectoryService(ProjectRepository projects, ProjectMemberRepository members, ProjectAccess access) {
		this.projects = projects;
		this.members = members;
		this.access = access;
	}

	@Override
	public ProjectRef requireView(long projectId, CurrentUser actor) {
		return toRef(access.view(projectId, actor));
	}

	@Override
	public ProjectRef requireManage(long projectId, CurrentUser actor) {
		return toRef(access.manage(projectId, actor, false));
	}

	@Override
	public Set<Long> visibleLiveProjectIds(CurrentUser actor) {
		return new HashSet<>(actor.isAdmin() ? projects.findLiveIds() : projects.findLiveIdsForMember(actor.id()));
	}

	@Override
	public Map<Long, ProjectRef> viewable(Collection<Long> projectIds, CurrentUser actor) {
		if (projectIds.isEmpty()) {
			return Map.of();
		}
		Map<Long, ProjectMember> mine = members.findByUserIdAndProjectIdIn(actor.id(), projectIds).stream()
				.collect(Collectors.toMap(ProjectMember::getProjectId, Function.identity()));
		return projects.findAllById(projectIds).stream()
				.filter(p -> actor.isAdmin() || mine.containsKey(p.getId()))
				.map(p -> toRef(p, mine.get(p.getId()), actor))
				.collect(Collectors.toMap(ProjectRef::id, Function.identity()));
	}

	@Override
	public boolean isMember(long projectId, long userId) {
		return members.existsByProjectIdAndUserId(projectId, userId);
	}

	@Override
	public List<ProjectInfo> visibleLiveProjects(CurrentUser actor) {
		List<Project> live = actor.isAdmin() ? projects.findByDeletedAtIsNull()
				: projects.findLiveForMember(actor.id());
		return live.stream()
				.map(p -> new ProjectInfo(p.getId(), p.getName(), p.getStatus().name(), p.getStartDate(), p.getEndDate()))
				.toList();
	}

	@Override
	public Set<Long> liveProjectIds(Collection<Long> projectIds) {
		if (projectIds.isEmpty()) {
			return Set.of();
		}
		return projects.findAllById(projectIds).stream()
				.filter(p -> !p.isArchived())
				.map(Project::getId)
				.collect(Collectors.toSet());
	}

	@Override
	public List<ProjectMembership> memberships(Collection<Long> projectIds) {
		if (projectIds.isEmpty()) {
			return List.of();
		}
		return members.findByProjectIdIn(projectIds).stream()
				.map(m -> new ProjectMembership(m.getProjectId(), m.getUserId(), m.getProjectRole().name()))
				.toList();
	}

	@Override
	public Set<Long> memberUserIds(Collection<Long> projectIds) {
		return projectIds.isEmpty() ? Set.of() : new HashSet<>(members.findUserIdsByProjectIds(projectIds));
	}

	private static ProjectRef toRef(Access granted) {
		Project p = granted.project();
		return new ProjectRef(p.getId(), p.getName(), p.isArchived(), granted.canManage());
	}

	private static ProjectRef toRef(Project p, ProjectMember membership, CurrentUser actor) {
		return new ProjectRef(p.getId(), p.getName(), p.isArchived(),
				ProjectAccess.canManage(actor, membership == null ? null : membership.getProjectRole()));
	}
}
