package com.taskflow.common.report;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;

/**
 * Answers a request with a report. The file is written to the disk first, row by row, and sent when it is complete: if
 * something fails halfway, the answer is a proper error and not half a file, and somebody with a slow connection does not keep
 * the database busy.
 */
public final class ReportDownload {

	private ReportDownload() {
	}

	public static void send(ReportDocument document, ReportFormat format, HttpServletResponse response) throws IOException {
		format.requireFits(document);
		Path file = Files.createTempFile("taskflow-report-", "." + format.extension());
		try {
			try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(file))) {
				format.write(document, out);
			}
			response.setContentType(format.mediaType().toString());
			response.setContentLengthLong(Files.size(file));
			response.setHeader(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
					.filename(document.fileName() + "." + format.extension()).build().toString());
			response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
			Files.copy(file, response.getOutputStream());
		} finally {
			Files.deleteIfExists(file);
		}
	}
}
