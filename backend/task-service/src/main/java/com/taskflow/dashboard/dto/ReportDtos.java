package com.taskflow.dashboard.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import com.taskflow.dashboard.dto.AnalyticsDtos.ProjectRow;
import com.taskflow.dashboard.dto.AnalyticsDtos.Totals;

/** /api/reports. */
public final class ReportDtos {

	private ReportDtos() {
	}

	public record ProjectReport(Instant generatedAt, String timeZone, LocalDate from, LocalDate to, Totals totals,
			List<ProjectRow> projects) {
	}

	/** A CSV download. */
	public record CsvFile(String filename, byte[] content) {
	}
}
