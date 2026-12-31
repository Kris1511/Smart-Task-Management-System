package com.taskflow.common.report;

import java.io.IOException;
import java.io.OutputStream;
import java.util.Locale;

import org.springframework.http.MediaType;

import com.taskflow.common.error.Exceptions.BadRequestException;

/** The kinds of files a report can be downloaded as. */
public enum ReportFormat {

	XLSX("vnd.openxmlformats-officedocument.spreadsheetml.sheet", 50_000) {
		@Override
		void write(ReportDocument document, OutputStream out) throws IOException {
			ExcelReportWriter.write(document, out);
		}
	},
	/** 5,000 rows are about 200 pages. */
	PDF("pdf", 5_000) {
		@Override
		void write(ReportDocument document, OutputStream out) {
			PdfReportWriter.write(document, out);
		}
	};

	private final MediaType mediaType;
	private final int maxRows;

	ReportFormat(String subtype, int maxRows) {
		this.mediaType = new MediaType("application", subtype);
		this.maxRows = maxRows;
	}

	/** @param extension "xlsx" or "pdf" */
	public static ReportFormat of(String extension) {
		return valueOf(extension.toUpperCase(Locale.ROOT));
	}

	public String extension() {
		return name().toLowerCase(Locale.ROOT);
	}

	public MediaType mediaType() {
		return mediaType;
	}

	public int maxRows() {
		return maxRows;
	}

	/** Refuses a report that has too many rows for this kind of file. */
	void requireFits(ReportDocument document) {
		if (document.rowCount() > maxRows) {
			throw new BadRequestException("This report has more than " + String.format(Locale.ENGLISH, "%,d", maxRows)
					+ " rows. Choose a shorter period or a single project"
					+ (this == PDF ? ", or download the Excel file." : "."));
		}
	}

	/** Does not close {@code out}. */
	abstract void write(ReportDocument document, OutputStream out) throws IOException;
}
