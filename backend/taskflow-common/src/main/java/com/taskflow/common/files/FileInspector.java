package com.taskflow.common.files;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;

/**
 * Looks into a file to see whether it is what its name says. This keeps web pages, programs and archives with a
 * harmless name out. It is no virus scanner: a real PDF or old Word file can still contain something bad.
 */
final class FileInspector {

	private static final byte[] PNG = { (byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n' };
	private static final byte[] JPG = { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF };
	private static final byte[] PDF = "%PDF-".getBytes(StandardCharsets.US_ASCII);
	/** The container of Office files up to 2003. Inside, the parts have names in UTF-16. */
	private static final byte[] OLE = { (byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0, (byte) 0xA1, (byte) 0xB1, 0x1A, (byte) 0xE1 };
	/** A PDF may start with a few other bytes; readers look for its mark in the first kilobyte. */
	private static final int PDF_SEARCH = 1024;

	private FileInspector() {
	}

	static boolean isReally(FileType type, Path file) throws IOException {
		return switch (type) {
			case PNG -> startsWith(file, PNG);
			case JPG -> startsWith(file, JPG);
			case PDF -> contains(head(file, PDF_SEARCH), PDF);
			case DOC -> startsWith(file, OLE) && containsAnywhere(file, List.of(utf16("WordDocument")));
			case XLS -> startsWith(file, OLE) && containsAnywhere(file, List.of(utf16("Workbook"), utf16("Book")));
			case DOCX -> isOfficeZip(file, "word/");
			case XLSX -> isOfficeZip(file, "xl/");
		};
	}

	/** Reads only the list of names in the archive; nothing is unpacked, so a "zip bomb" has no effect. */
	private static boolean isOfficeZip(Path file, String folder) throws IOException {
		try (ZipFile zip = new ZipFile(file.toFile())) {
			boolean macros = zip.stream().map(ZipEntry::getName).anyMatch(name -> name.endsWith("vbaProject.bin"));
			return !macros && zip.getEntry("[Content_Types].xml") != null
					&& zip.stream().map(ZipEntry::getName).anyMatch(name -> name.startsWith(folder) && name.endsWith(".xml"));
		}
		catch (ZipException | IllegalArgumentException e) { // not an archive, or one with unreadable names
			return false;
		}
	}

	private static boolean startsWith(Path file, byte[] mark) throws IOException {
		return Arrays.equals(head(file, mark.length), mark);
	}

	private static byte[] head(Path file, int length) throws IOException {
		try (InputStream in = Files.newInputStream(file)) {
			return in.readNBytes(length);
		}
	}

	private static byte[] utf16(String name) {
		return name.getBytes(StandardCharsets.UTF_16LE);
	}

	private static boolean contains(byte[] content, byte[] mark) {
		for (int i = 0; i <= content.length - mark.length; i++) {
			if (Arrays.equals(content, i, i + mark.length, mark, 0, mark.length)) {
				return true;
			}
		}
		return false;
	}

	/** Reads piece by piece, each overlapping the last, instead of keeping the file in memory. */
	private static boolean containsAnywhere(Path file, List<byte[]> marks) throws IOException {
		int overlap = marks.stream().mapToInt(mark -> mark.length).max().orElse(0);
		byte[] piece = new byte[64 * 1024];
		int kept = 0;
		try (InputStream in = new BufferedInputStream(Files.newInputStream(file))) {
			for (int read = in.readNBytes(piece, kept, piece.length - kept); read > 0;
					read = in.readNBytes(piece, kept, piece.length - kept)) {
				byte[] content = Arrays.copyOf(piece, kept + read);
				if (marks.stream().anyMatch(mark -> contains(content, mark))) {
					return true;
				}
				kept = Math.min(overlap, content.length);
				System.arraycopy(content, content.length - kept, piece, 0, kept);
			}
		}
		return false;
	}
}
