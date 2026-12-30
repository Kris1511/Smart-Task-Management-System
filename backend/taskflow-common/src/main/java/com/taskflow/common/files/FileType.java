package com.taskflow.common.files;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** The kinds of files people can attach. */
public enum FileType {
	PDF("application/pdf", "pdf"),
	DOC("application/msword", "doc"),
	DOCX("application/vnd.openxmlformats-officedocument.wordprocessingml.document", "docx"),
	XLS("application/vnd.ms-excel", "xls"),
	XLSX("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "xlsx"),
	PNG("image/png", "png"),
	JPG("image/jpeg", "jpg", "jpeg");

	public static final String ALLOWED = "PDF, DOC, DOCX, XLS, XLSX, PNG and JPG";

	private final String contentType;
	private final List<String> endings;

	FileType(String contentType, String... endings) {
		this.contentType = contentType;
		this.endings = List.of(endings);
	}

	/** What the server says the file is. The browser's own claim is never used. */
	public String contentType() {
		return contentType;
	}

	/** By the ending of the name only; {@link FileInspector} checks the content. */
	static Optional<FileType> byName(String fileName) {
		String ending = fileName.substring(fileName.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
		return Arrays.stream(values()).filter(type -> type.endings.contains(ending)).findFirst();
	}
}
