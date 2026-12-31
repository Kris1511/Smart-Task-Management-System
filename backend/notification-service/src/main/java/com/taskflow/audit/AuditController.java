package com.taskflow.audit;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.taskflow.audit.AuditDtos.AuditEntry;
import com.taskflow.audit.AuditLogService.AuditFilter;
import com.taskflow.common.audit.AuditAction;
import com.taskflow.common.audit.AuditEvent;
import com.taskflow.common.audit.AuditSubject;
import com.taskflow.common.events.EventKind;
import com.taskflow.common.events.HttpEventDelivery;
import com.taskflow.common.report.ReportDownload;
import com.taskflow.common.report.ReportFormat;
import com.taskflow.common.security.CurrentUser;
import com.taskflow.common.web.PageResponse;
import com.taskflow.common.web.TimeZones;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

/** The audit log: administrators read it, the services add to it. There is no way to change it. */
@Tag(name = "Administration", description = "For administrators.")
@RestController
public class AuditController {

	private final AuditLogService audit;
	private final AuditReport report;

	public AuditController(AuditLogService audit, AuditReport report) {
		this.audit = audit;
		this.report = report;
	}

	/** {@code from} is included, {@code to} is not. {@code action} can be given several times. */
	@Operation(summary = "Search the audit log",
			description = "Newest first. `from` is included, `to` is not. `action` can be given several times.")
	@GetMapping("/api/audit")
	@PreAuthorize("hasRole('ADMIN')")
	public PageResponse<AuditEntry> search(
			@RequestParam(required = false) Instant from,
			@RequestParam(required = false) Instant to,
			@RequestParam(required = false) Long userId,
			@RequestParam(required = false) List<AuditAction> action,
			@RequestParam(required = false) AuditSubject subjectType,
			@RequestParam(required = false) Long subjectId,
			@RequestParam(required = false) Long projectId,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "50") int size) {
		return audit.search(new AuditFilter(from, to, userId, action, subjectType, subjectId, projectId), page, size);
	}

	/** All entries that {@link #search} would find with the same filters. {@code tz}: the time zone of the times in the file. */
	@Operation(summary = "The audit log as an Excel or PDF file",
			description = "The filters of the search. An Excel file holds up to 50,000 entries, a PDF up to 5,000; the answer is "
				+ "400 if there are more.")
	@ApiResponse(responseCode = "200", content = {
			@Content(mediaType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
					schema = @Schema(type = "string", format = "binary")),
			@Content(mediaType = "application/pdf", schema = @Schema(type = "string", format = "binary")) })
	@GetMapping("/api/audit/export.{format:xlsx|pdf}")
	@PreAuthorize("hasRole('ADMIN')")
	public void export(
			@Parameter(schema = @Schema(allowableValues = { "xlsx", "pdf" })) @PathVariable String format,
			@RequestParam(required = false) Instant from,
			@RequestParam(required = false) Instant to,
			@RequestParam(required = false) Long userId,
			@RequestParam(required = false) List<AuditAction> action,
			@RequestParam(required = false) AuditSubject subjectType,
			@RequestParam(required = false) Long subjectId,
			@RequestParam(required = false) Long projectId,
			@RequestParam(required = false) String tz,
			CurrentUser actor, HttpServletResponse response) throws IOException {
		ReportDownload.send(report.document(new AuditFilter(from, to, userId, action, subjectType, subjectId, projectId),
				TimeZones.parse(tz), actor), ReportFormat.of(format), response);
	}

	/** Guarded like every internal endpoint, see {@code InternalEventController}. */
	@PostMapping(EventKind.Paths.AUDIT)
	@PreAuthorize("hasRole('SERVICE')")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void add(@RequestHeader(HttpEventDelivery.EVENT_ID_HEADER) UUID eventId, @Valid @RequestBody AuditEvent event) {
		audit.add(eventId, event);
	}
}
