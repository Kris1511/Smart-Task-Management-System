package com.taskflow.project.service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.taskflow.auth.api.UserDirectory;
import com.taskflow.auth.api.UserSummary;
import com.taskflow.common.error.Exceptions.BadRequestException;
import com.taskflow.common.error.Exceptions.ConflictException;
import com.taskflow.common.error.Exceptions.NotFoundException;
import com.taskflow.common.security.CurrentUser;
import com.taskflow.common.security.Role;
import com.taskflow.project.api.ProjectMemberRemovedEvent;
import com.taskflow.project.dto.ProjectDtos.AddMemberRequest;
import com.taskflow.project.dto.ProjectDtos.MemberResponse;
import com.taskflow.project.entity.ProjectMember;
import com.taskflow.project.entity.ProjectRole;
import com.taskflow.project.repository.ProjectMemberRepository;

/** Project membership (FR-04). Viewing needs project access; changes need manage rights. */
@Service
public class ProjectMemberService {

	private static final Comparator<MemberResponse> ORDER = Comparator
			.comparing(MemberResponse::projectRole) // OWNER, MANAGER, MEMBER
			.thenComparing(MemberResponse::fullName, String.CASE_INSENSITIVE_ORDER);

	private final ProjectMemberRepository members;
	private final ProjectAccess access;
	private final UserDirectory directory;
	private final ApplicationEventPublisher events;
	private final Clock clock;

	public ProjectMemberService(ProjectMemberRepository members, ProjectAccess access, UserDirectory directory,
			ApplicationEventPublisher events, Clock clock) {
		this.members = members;
		this.access = access;
		this.directory = directory;
		this.events = events;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public List<MemberResponse> list(long projectId, CurrentUser actor) {
		access.view(projectId, actor);
		List<ProjectMember> rows = members.findByProjectId(projectId);
		Map<Long, UserSummary> users = directory.findByIds(rows.stream().map(ProjectMember::getUserId).toList());
		return rows.stream().map(m -> toResponse(m, users.get(m.getUserId()))).sorted(ORDER).toList();
	}

	@Transactional
	public MemberResponse add(long projectId, AddMemberRequest request, CurrentUser actor) {
		access.manage(projectId, actor, false);
		ProjectRole role = request.projectRole() == null ? ProjectRole.MEMBER : request.projectRole();
		UserSummary user = directory.findById(request.userId())
				.filter(UserSummary::active)
				.orElseThrow(() -> new BadRequestException("That user does not exist or has been deactivated."));
		checkAssignable(role, user);
		if (members.existsByProjectIdAndUserId(projectId, user.id())) {
			throw new ConflictException(user.fullName() + " is already a member of this project.");
		}
		ProjectMember member = members.saveAndFlush(new ProjectMember(projectId, user.id(), role, now()));
		return toResponse(member, user);
	}

	@Transactional
	public MemberResponse changeRole(long projectId, long userId, ProjectRole role, CurrentUser actor) {
		access.manage(projectId, actor, false);
		ProjectMember member = find(projectId, userId);
		if (member.getProjectRole() == ProjectRole.OWNER) {
			throw new BadRequestException("The project owner's role cannot be changed.");
		}
		UserSummary user = directory.findById(userId).orElse(null);
		checkAssignable(role, user);
		member.setProjectRole(role);
		return toResponse(members.saveAndFlush(member), user);
	}

	/** Removes the member; listeners (the task module) unassign their unfinished tasks in the same transaction. */
	@Transactional
	public void remove(long projectId, long userId, CurrentUser actor) {
		access.manage(projectId, actor, false);
		ProjectMember member = find(projectId, userId);
		if (member.getProjectRole() == ProjectRole.OWNER) {
			throw new BadRequestException("The project owner cannot be removed.");
		}
		members.delete(member);
		events.publishEvent(new ProjectMemberRemovedEvent(projectId, userId, actor.id()));
	}

	/** OWNER is set only at creation; MANAGER requires an account that may manage projects. */
	private static void checkAssignable(ProjectRole role, UserSummary user) {
		if (role == ProjectRole.OWNER) {
			throw new BadRequestException("A project has exactly one owner, set when it is created.");
		}
		if (role == ProjectRole.MANAGER && (user == null || user.role() == Role.EMPLOYEE)) {
			throw new BadRequestException("Only project managers and administrators can be made project managers.");
		}
	}

	private ProjectMember find(long projectId, long userId) {
		return members.findByProjectIdAndUserId(projectId, userId)
				.orElseThrow(() -> new NotFoundException("That user is not a member of this project."));
	}

	private static MemberResponse toResponse(ProjectMember member, UserSummary user) {
		if (user == null) {
			return new MemberResponse(member.getUserId(), "Unknown user", null, null, null, false,
					member.getProjectRole(), member.getJoinedAt());
		}
		return new MemberResponse(user.id(), user.fullName(), user.email(), user.jobTitle(), user.role(), user.active(),
				member.getProjectRole(), member.getJoinedAt());
	}

	private Instant now() {
		return Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
	}
}
