package com.taskflow.dashboard.web;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Locale;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.taskflow.common.report.ReportDownload;
import com.taskflow.common.report.ReportFormat;
import com.taskflow.common.security.CurrentUser;
import com.taskflow.common.web.TimeZones;
import com.taskflow.dashboard.dto.ReportDtos.CsvFile;
import com.taskflow.dashboard.dto.ReportDtos.ProductivityReport;
import com.taskflow.dashboard.dto.ReportDtos.ProjectReport;
import com.taskflow.dashboard.dto.ReportDtos.TimeReport;
import com.taskflow.dashboard.service.ProductivityService;
import com.taskflow.dashboard.service.ReportExportService;
import com.taskflow.dashboard.service.ReportService;
import com.taskflow.dashboard.service.TimeReportService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

/**
 * /api/reports — ADMIN and PROJECT_MANAGER only. Guarded by the URL rule in ReportSecurityConfig, by
 * {@code @PreAuthorize} here and again in {@link ReportService}.
 */
@Tag(name = "Reports", description = "For administrators and project managers.")
@RestController
@RequestMapping("/api/reports")
@PreAuthorize("hasAnyRole('ADMIN', 'PROJECT_MANAGER')")
public class ReportController {

	private static final MediaType CSV = new MediaType("text", "csv", StandardCharsets.UTF_8);

	private final ReportService reports;
	private final TimeReportService timeReports;
	private final ProductivityService productivity;
	private final ReportExportService exports;

	public ReportController(ReportService reports, TimeReportService timeReports, ProductivityService productivity,
			ReportExportService exports) {
		this.reports = reports;
		this.timeReports = timeReports;
		this.productivity = productivity;
		this.exports = exports;
	}

	/** What each person finished, in the projects the caller manages. */
	@Operation(summary = "What each person completed in a period", description = "In the projects you manage.")
	@GetMapping("/productivity")
	public ProductivityReport productivity(
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(required = false) String tz,
			@RequestParam(required = false) Long projectId,
			CurrentUser actor) {
		return productivity.report(actor, from, to, TimeZones.parse(tz), projectId);
	}

	@Operation(summary = "A report as an Excel or PDF file",
			description = "Productivity and time cover the projects you manage, the others all projects you can see. An Excel "
				+ "file holds up to 50,000 rows, a PDF up to 5,000; the answer is 400 if there are more.")
	@ApiResponse(responseCode = "200", content = {
			@Content(mediaType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
					schema = @Schema(type = "string", format = "binary")),
			@Content(mediaType = "application/pdf", schema = @Schema(type = "string", format = "binary")) })
	@GetMapping("/{report:projects|tasks|productivity|workload|time|overdue}.{format:xlsx|pdf}")
	public void export(
			@Parameter(schema = @Schema(allowableValues = { "projects", "tasks", "productivity", "workload", "time", "overdue" }))
			@PathVariable String report,
			@Parameter(schema = @Schema(allowableValues = { "xlsx", "pdf" })) @PathVariable String format,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(required = false) String tz,
			@RequestParam(required = false) Long projectId,
			CurrentUser actor, HttpServletResponse response) throws IOException {
		ReportDownload.send(exports.document(ReportExportService.Kind.valueOf(report.toUpperCase(Locale.ROOT)), actor, from, to,
				TimeZones.parse(tz), projectId), ReportFormat.of(format), response);
	}

	/** Recorded time in the projects the caller manages. */
	@Operation(summary = "The time recorded in a period", description = "In the projects you manage.")
	@GetMapping("/time")
	public TimeReport time(
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(required = false) String tz,
			@RequestParam(required = false) Long projectId,
			CurrentUser actor) {
		return timeReports.report(actor, from, to, TimeZones.parse(tz), projectId);
	}

	@Operation(summary = "The projects in a period")
	@GetMapping("/projects")
	public ProjectReport projects(
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(required = false) String tz,
			@RequestParam(required = false) Long projectId,
			CurrentUser actor) {
		return reports.projectReport(actor, from, to, TimeZones.parse(tz), projectId);
	}

	@Operation(summary = "The projects as a CSV file")
	@ApiResponse(responseCode = "200", content = @Content(mediaType = "text/csv", schema = @Schema(type = "string")))
	@GetMapping("/projects.csv")
	public ResponseEntity<byte[]> projectsCsv(
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(required = false) String tz,
			@RequestParam(required = false) Long projectId,
			CurrentUser actor) {
		return download(reports.projectCsv(actor, from, to, TimeZones.parse(tz), projectId));
	}

	@Operation(summary = "The tasks as a CSV file")
	@ApiResponse(responseCode = "200", content = @Content(mediaType = "text/csv", schema = @Schema(type = "string")))
	@GetMapping("/tasks.csv")
	public ResponseEntity<byte[]> tasksCsv(
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(required = false) String tz,
			@RequestParam(required = false) Long projectId,
			CurrentUser actor) {
		return download(reports.taskCsv(actor, from, to, TimeZones.parse(tz), projectId));
	}

	private static ResponseEntity<byte[]> download(CsvFile file) {
		return ResponseEntity.ok()
				.contentType(CSV)
				.header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(file.filename()).build().toString())
				.header(HttpHeaders.CACHE_CONTROL, "no-store")
				.body(file.content());
	}
}
