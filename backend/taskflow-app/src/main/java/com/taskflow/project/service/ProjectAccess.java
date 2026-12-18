package com.taskflow.project.service;

import org.springframework.stereotype.Component;

import com.taskflow.common.error.Exceptions.ConflictException;
import com.taskflow.common.error.Exceptions.ForbiddenException;
import com.taskflow.common.error.Exceptions.NotFoundException;
import com.taskflow.common.security.CurrentUser;
import com.taskflow.common.security.Role;
import com.taskflow.project.entity.Project;
import com.taskflow.project.entity.ProjectMember;
import com.taskflow.project.entity.ProjectRole;
import com.taskflow.project.repository.ProjectMemberRepository;
import com.taskflow.project.repository.ProjectRepository;

/**
 * The single place that decides who may see and who may change a project (SRS §2, CLAUDE.md §4):
 * <ul>
 * <li><b>view</b> — ADMIN, or any member of the project. Everyone else gets 404, so the existence of
 * a project is not revealed to non-members;</li>
 * <li><b>manage</b> (edit, archive, members) — ADMIN, or a PROJECT_MANAGER whose project role is
 * OWNER or MANAGER. Other members get 403.</li>
 * </ul>
 * The caller's role comes from the validated token, never from the request.
 */
@Component
public class ProjectAccess {

	private final ProjectRepository projects;
	private final ProjectMemberRepository members;

	public ProjectAccess(ProjectRepository projects, ProjectMemberRepository members) {
		this.projects = projects;
		this.members = members;
	}

	/** A project the caller may view, with the caller's membership (null for a non-member admin). */
	public record Access(Project project, ProjectMember membership, boolean canManage) {

		public ProjectRole myRole() {
			return membership == null ? null : membership.getProjectRole();
		}
	}

	public Access view(long projectId, CurrentUser actor) {
		Project project = projects.findById(projectId).orElseThrow(() -> notFound(projectId));
		ProjectMember membership = members.findByProjectIdAndUserId(projectId, actor.id()).orElse(null);
		if (membership == null && !actor.isAdmin()) {
			throw notFound(projectId);
		}
		return new Access(project, membership, canManage(actor, membership == null ? null : membership.getProjectRole()));
	}

	/** View access plus manage rights; archived projects are read-only unless {@code allowArchived}. */
	public Access manage(long projectId, CurrentUser actor, boolean allowArchived) {
		Access access = view(projectId, actor);
		if (!access.canManage()) {
			throw new ForbiddenException("Only the project's owner, its managers or an administrator can do that.");
		}
		if (!allowArchived && access.project().isArchived()) {
			throw new ConflictException("This project is archived. Restore it before making changes.");
		}
		return access;
	}

	public static boolean canManage(CurrentUser actor, ProjectRole myRole) {
		return actor.isAdmin() || (actor.role() == Role.PROJECT_MANAGER && myRole != null && myRole.canManage());
	}

	private static NotFoundException notFound(long projectId) {
		return new NotFoundException("Project " + projectId + " was not found.");
	}
}
