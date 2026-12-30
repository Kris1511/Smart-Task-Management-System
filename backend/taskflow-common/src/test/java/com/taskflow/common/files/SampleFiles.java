package com.taskflow.common.files;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** The smallest contents that count as each kind of file. */
final class SampleFiles {

	private static final byte[] OLE = { (byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0, (byte) 0xA1, (byte) 0xB1, 0x1A, (byte) 0xE1 };

	private SampleFiles() {
	}

	static byte[] of(FileType type) {
		return switch (type) {
			case PDF -> text("%PDF-1.7\n%%EOF");
			case PNG -> new byte[] { (byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 0 };
			case JPG -> new byte[] { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0 };
			case DOC -> ole("WordDocument", 0);
			case XLS -> ole("Workbook", 0);
			case DOCX -> zip("[Content_Types].xml", "word/document.xml");
			case XLSX -> zip("[Content_Types].xml", "xl/workbook.xml");
		};
	}

	static byte[] text(String text) {
		return text.getBytes(StandardCharsets.UTF_8);
	}

	/** An old Office file with a part of this name, {@code before} bytes after the beginning. */
	static byte[] ole(String part, int before) {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		out.writeBytes(OLE);
		out.writeBytes(new byte[before]);
		out.writeBytes(part.getBytes(StandardCharsets.UTF_16LE));
		return out.toByteArray();
	}

	static byte[] zip(String... entries) {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		try (ZipOutputStream zip = new ZipOutputStream(out)) {
			for (String entry : entries) {
				zip.putNextEntry(new ZipEntry(entry));
				zip.write(text("<x/>"));
				zip.closeEntry();
			}
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		return out.toByteArray();
	}
}
