package com.taskflow.dashboard.web;

import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.taskflow.common.security.CurrentUser;
import com.taskflow.dashboard.dto.AnalyticsDtos.AnalyticsSummary;
import com.taskflow.dashboard.service.AnalyticsService;
import com.taskflow.dashboard.service.DashboardService;

/** /api/analytics — scoped to the projects the caller can see. Dates are local dates in {@code tz}. */
@RestController
@RequestMapping("/api/analytics")
public class AnalyticsController {

	private final AnalyticsService analytics;

	public AnalyticsController(AnalyticsService analytics) {
		this.analytics = analytics;
	}

	@GetMapping
	public AnalyticsSummary analytics(
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(required = false) String tz,
			@RequestParam(required = false) Long projectId,
			CurrentUser actor) {
		return analytics.analytics(actor, from, to, DashboardService.parseZone(tz), projectId);
	}
}
