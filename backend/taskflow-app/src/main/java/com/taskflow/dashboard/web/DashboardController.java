package com.taskflow.dashboard.web;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.taskflow.common.security.CurrentUser;
import com.taskflow.dashboard.dto.DashboardDtos.DashboardSummary;
import com.taskflow.dashboard.service.DashboardService;

/** /api/dashboard — FR-07. Scoped to the projects the caller can see. */
@RestController
@RequestMapping("/api/dashboard")
public class DashboardController {

	private final DashboardService dashboard;

	public DashboardController(DashboardService dashboard) {
		this.dashboard = dashboard;
	}

	/** {@code tz}: the viewer's IANA time zone, used for "today" and the activity buckets (default UTC). */
	@GetMapping("/summary")
	public DashboardSummary summary(@RequestParam(required = false) String tz, CurrentUser actor) {
		return dashboard.summary(actor, DashboardService.parseZone(tz));
	}
}
