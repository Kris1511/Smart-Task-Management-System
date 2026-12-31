package com.taskflow.dashboard.web;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.taskflow.common.security.CurrentUser;
import com.taskflow.common.web.PageResponse;
import com.taskflow.dashboard.dto.TeamDtos.TeamMember;
import com.taskflow.dashboard.service.TeamService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

/** /api/team — members of the projects the caller can see, with their workload. */
@Tag(name = "Figures")
@RestController
@RequestMapping("/api/team")
public class TeamController {

	private final TeamService team;

	public TeamController(TeamService team) {
		this.team = team;
	}

	@Operation(summary = "The people in your projects and their workload")
	@GetMapping
	public PageResponse<TeamMember> list(
			@RequestParam(required = false) String q,
			@RequestParam(required = false) Long projectId,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size,
			@RequestParam(required = false) String sort,
			CurrentUser actor) {
		return team.team(q, projectId, page, size, sort, actor);
	}
}
