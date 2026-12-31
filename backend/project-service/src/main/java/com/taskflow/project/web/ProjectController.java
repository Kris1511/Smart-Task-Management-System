package com.taskflow.project.web;

import java.net.URI;
import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.taskflow.common.security.CurrentUser;
import com.taskflow.common.web.PageResponse;
import com.taskflow.project.dto.ProjectDtos.AddMemberRequest;
import com.taskflow.project.dto.ProjectDtos.CreateProjectRequest;
import com.taskflow.project.dto.ProjectDtos.MemberResponse;
import com.taskflow.project.dto.ProjectDtos.ProjectResponse;
import com.taskflow.project.dto.ProjectDtos.UpdateMemberRequest;
import com.taskflow.project.dto.ProjectDtos.UpdateProjectRequest;
import com.taskflow.project.entity.ProjectStatus;
import com.taskflow.project.service.ProjectMemberService;
import com.taskflow.project.service.ProjectService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

/** /api/projects — FR-03 (projects) and FR-04 (members). Every rule is enforced in the services. */
@Tag(name = "Projects")
@RestController
@RequestMapping("/api/projects")
public class ProjectController {

	private final ProjectService projects;
	private final ProjectMemberService members;

	public ProjectController(ProjectService projects, ProjectMemberService members) {
		this.projects = projects;
		this.members = members;
	}

	@Operation(summary = "Create a project",
			description = "For administrators and project managers. Whoever creates it is its owner.")
	@ApiResponse(responseCode = "201", useReturnTypeSchema = true)
	@PostMapping
	@PreAuthorize("hasAnyRole('ADMIN', 'PROJECT_MANAGER')")
	public ResponseEntity<ProjectResponse> create(@Valid @RequestBody CreateProjectRequest request, CurrentUser actor) {
		ProjectResponse created = projects.create(request, actor);
		return ResponseEntity.created(URI.create("/api/projects/" + created.id())).body(created);
	}

	@Operation(summary = "List projects", description = "Those you are a member of; administrators see all.")
	@GetMapping
	public PageResponse<ProjectResponse> list(
			@RequestParam(required = false) String q,
			@RequestParam(required = false) ProjectStatus status,
			@RequestParam(defaultValue = "false") boolean archived,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size,
			@RequestParam(required = false) String sort,
			CurrentUser actor) {
		return projects.search(q, status, archived, page, size, sort, actor);
	}

	@Operation(summary = "One project")
	@GetMapping("/{projectId}")
	public ProjectResponse get(@PathVariable long projectId, CurrentUser actor) {
		return projects.get(projectId, actor);
	}

	@Operation(summary = "Change a project",
			description = "Replaces all fields: one that is left out is cleared. With `version`, the answer is 409 if somebody "
				+ "has changed the project since.")
	@PutMapping("/{projectId}")
	public ProjectResponse update(@PathVariable long projectId, @Valid @RequestBody UpdateProjectRequest request,
			CurrentUser actor) {
		return projects.update(projectId, request, actor);
	}

	/** Archives (soft-deletes) the project. */
	@Operation(summary = "Archive a project")
	@ApiResponse(responseCode = "204")
	@DeleteMapping("/{projectId}")
	public ResponseEntity<Void> archive(@PathVariable long projectId, CurrentUser actor) {
		projects.archive(projectId, actor);
		return ResponseEntity.noContent().build();
	}

	@Operation(summary = "Restore an archived project")
	@PostMapping("/{projectId}/restore")
	public ProjectResponse restore(@PathVariable long projectId, CurrentUser actor) {
		return projects.restore(projectId, actor);
	}

	@Operation(summary = "The members of a project")
	@GetMapping("/{projectId}/members")
	public List<MemberResponse> members(@PathVariable long projectId, CurrentUser actor) {
		return members.list(projectId, actor);
	}

	@Operation(summary = "Add a member")
	@ApiResponse(responseCode = "201", useReturnTypeSchema = true)
	@PostMapping("/{projectId}/members")
	public ResponseEntity<MemberResponse> addMember(@PathVariable long projectId,
			@Valid @RequestBody AddMemberRequest request, CurrentUser actor) {
		MemberResponse added = members.add(projectId, request, actor);
		return ResponseEntity.created(URI.create("/api/projects/" + projectId + "/members/" + added.userId())).body(added);
	}

	@Operation(summary = "Change the role of a member in the project")
	@PatchMapping("/{projectId}/members/{userId}")
	public MemberResponse changeMemberRole(@PathVariable long projectId, @PathVariable long userId,
			@Valid @RequestBody UpdateMemberRequest request, CurrentUser actor) {
		return members.changeRole(projectId, userId, request.projectRole(), actor);
	}

	@Operation(summary = "Remove a member",
			description = "Their unfinished tasks in the project are then assigned to nobody.")
	@ApiResponse(responseCode = "204")
	@DeleteMapping("/{projectId}/members/{userId}")
	public ResponseEntity<Void> removeMember(@PathVariable long projectId, @PathVariable long userId,
			CurrentUser actor) {
		members.remove(projectId, userId, actor);
		return ResponseEntity.noContent().build();
	}
}
