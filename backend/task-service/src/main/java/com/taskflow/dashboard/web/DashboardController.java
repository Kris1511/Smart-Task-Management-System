package com.taskflow.dashboard.web;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.taskflow.common.security.CurrentUser;
import com.taskflow.common.web.TimeZones;
import com.taskflow.dashboard.dto.DashboardDtos.DashboardSummary;
import com.taskflow.dashboard.dto.InsightDtos.DashboardInsights;
import com.taskflow.dashboard.service.DashboardInsightsService;
import com.taskflow.dashboard.service.DashboardService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

/** /api/dashboard — FR-07. Scoped to the projects the caller can see. */
@Tag(name = "Figures")
@RestController
@RequestMapping("/api/dashboard")
public class DashboardController {

	private final DashboardService dashboard;
	private final DashboardInsightsService insights;

	public DashboardController(DashboardService dashboard, DashboardInsightsService insights) {
		this.dashboard = dashboard;
		this.insights = insights;
	}

	/** {@code tz}: the viewer's IANA time zone, used for "today" and the activity buckets (default UTC). */
	@Operation(summary = "The figures of the dashboard",
			description = "For the projects you can see. A figure that cannot be calculated is null.")
	@GetMapping("/summary")
	public DashboardSummary summary(@RequestParam(required = false) String tz, CurrentUser actor) {
		return dashboard.summary(actor, TimeZones.parse(tz));
	}

	/** {@code tz} decides what "today", a week and a month are. */
	@Operation(summary = "The lists and trends of the dashboard",
			description = "Your tasks for today, upcoming deadlines, overdue tasks, tasks per week and month, workload, projects "
				+ "at risk, and estimated against recorded time. For the projects you can see.")
	@GetMapping("/insights")
	public DashboardInsights insights(@RequestParam(required = false) String tz, CurrentUser actor) {
		return insights.insights(actor, TimeZones.parse(tz));
	}
}
