package com.taskflow.project.web;

import java.util.Collection;
import java.util.List;
import java.util.Set;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.taskflow.common.security.CurrentUser;
import com.taskflow.common.security.Role;
import com.taskflow.project.api.HttpProjectDirectory;
import com.taskflow.project.api.ProjectDirectory;
import com.taskflow.project.api.ProjectIdsRequest;
import com.taskflow.project.api.ProjectInfo;
import com.taskflow.project.api.ProjectMembership;
import com.taskflow.project.api.ProjectRef;

import jakarta.validation.Valid;

/**
 * Project access checks and lookups for the other services, called through {@link HttpProjectDirectory}. Guarded
 * twice: the service-token filter chain on {@code /internal/**} and {@code @PreAuthorize} here. Never routed by the
 * gateway. {@code userId} and {@code role} are the signed-in user's, vouched for by the calling service, which read
 * them from the validated access token; a browser cannot reach these endpoints to supply its own.
 */
@RestController
@RequestMapping(HttpProjectDirectory.BASE_PATH)
@PreAuthorize("hasRole('SERVICE')")
public class InternalProjectController {

	private final ProjectDirectory directory;

	public InternalProjectController(ProjectDirectory directory) {
		this.directory = directory;
	}

	/** 404 if the user may not view the project; with {@code manage}, also 403 (not a manager) and 409 (archived). */
	@GetMapping("/{projectId}/access")
	public ProjectRef access(@PathVariable long projectId, @RequestParam boolean manage, @RequestParam long userId,
			@RequestParam Role role) {
		CurrentUser actor = new CurrentUser(userId, role);
		return manage ? directory.requireManage(projectId, actor) : directory.requireView(projectId, actor);
	}

	/** Live projects the user may view, IDs only. */
	@GetMapping("/visible-ids")
	public Set<Long> visibleIds(@RequestParam long userId, @RequestParam Role role) {
		return directory.visibleLiveProjectIds(new CurrentUser(userId, role));
	}

	/** Live projects the user may view. */
	@GetMapping("/visible")
	public List<ProjectInfo> visible(@RequestParam long userId, @RequestParam Role role) {
		return directory.visibleLiveProjects(new CurrentUser(userId, role));
	}

	/** Those among the given projects (archived ones too) that the user may view; the others are left out. */
	@PostMapping("/viewable")
	public Collection<ProjectRef> viewable(@Valid @RequestBody ProjectIdsRequest request, @RequestParam long userId,
			@RequestParam Role role) {
		return directory.viewable(request.projectIds(), new CurrentUser(userId, role)).values();
	}

	@GetMapping("/{projectId}/members/{userId}")
	public boolean isMember(@PathVariable long projectId, @PathVariable long userId) {
		return directory.isMember(projectId, userId);
	}

	/** Those among the given projects that exist and are not archived. */
	@PostMapping("/live-ids")
	public Set<Long> liveIds(@Valid @RequestBody ProjectIdsRequest request) {
		return directory.liveProjectIds(request.projectIds());
	}

	@PostMapping("/memberships")
	public List<ProjectMembership> memberships(@Valid @RequestBody ProjectIdsRequest request) {
		return directory.memberships(request.projectIds());
	}
}
