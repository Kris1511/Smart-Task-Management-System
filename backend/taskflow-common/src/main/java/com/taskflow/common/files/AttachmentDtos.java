package com.taskflow.common.files;

import java.time.Instant;

import org.springframework.core.io.Resource;

public final class AttachmentDtos {

	private AttachmentDtos() {
	}

	public record Uploader(long id, String fullName) {
	}

	/** {@code canChange}: the caller may replace and delete it. */
	public record AttachmentResponse(long id, String fileName, FileType type, long size, Uploader uploadedBy, Instant uploadedAt,
			boolean canChange) {
	}

	/** A file to be sent to the browser. */
	public record Download(String fileName, FileType type, Resource content) {
	}
}
