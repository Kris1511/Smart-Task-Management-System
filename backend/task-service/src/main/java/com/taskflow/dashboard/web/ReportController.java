package com.taskflow.dashboard.web;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.taskflow.common.security.CurrentUser;
import com.taskflow.dashboard.dto.ReportDtos.CsvFile;
import com.taskflow.dashboard.dto.ReportDtos.ProjectReport;
import com.taskflow.dashboard.dto.ReportDtos.TimeReport;
import com.taskflow.dashboard.service.DashboardService;
import com.taskflow.dashboard.service.ReportService;
import com.taskflow.dashboard.service.TimeReportService;

/**
 * /api/reports — ADMIN and PROJECT_MANAGER only. Guarded by the URL rule in ReportSecurityConfig, by
 * {@code @PreAuthorize} here and again in {@link ReportService}.
 */
@RestController
@RequestMapping("/api/reports")
@PreAuthorize("hasAnyRole('ADMIN', 'PROJECT_MANAGER')")
public class ReportController {

	private static final MediaType CSV = new MediaType("text", "csv", StandardCharsets.UTF_8);

	private final ReportService reports;
	private final TimeReportService timeReports;

	public ReportController(ReportService reports, TimeReportService timeReports) {
		this.reports = reports;
		this.timeReports = timeReports;
	}

	/** Recorded time in the projects the caller manages. */
	@GetMapping("/time")
	public TimeReport time(
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(required = false) String tz,
			@RequestParam(required = false) Long projectId,
			CurrentUser actor) {
		return timeReports.report(actor, from, to, DashboardService.parseZone(tz), projectId);
	}

	@GetMapping("/projects")
	public ProjectReport projects(
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(required = false) String tz,
			@RequestParam(required = false) Long projectId,
			CurrentUser actor) {
		return reports.projectReport(actor, from, to, DashboardService.parseZone(tz), projectId);
	}

	@GetMapping("/projects.csv")
	public ResponseEntity<byte[]> projectsCsv(
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(required = false) String tz,
			@RequestParam(required = false) Long projectId,
			CurrentUser actor) {
		return download(reports.projectCsv(actor, from, to, DashboardService.parseZone(tz), projectId));
	}

	@GetMapping("/tasks.csv")
	public ResponseEntity<byte[]> tasksCsv(
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(required = false) String tz,
			@RequestParam(required = false) Long projectId,
			CurrentUser actor) {
		return download(reports.taskCsv(actor, from, to, DashboardService.parseZone(tz), projectId));
	}

	private static ResponseEntity<byte[]> download(CsvFile file) {
		return ResponseEntity.ok()
				.contentType(CSV)
				.header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(file.filename()).build().toString())
				.header(HttpHeaders.CACHE_CONTROL, "no-store")
				.body(file.content());
	}
}
