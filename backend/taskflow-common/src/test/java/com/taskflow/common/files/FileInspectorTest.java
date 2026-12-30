package com.taskflow.common.files;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

class FileInspectorTest {

	@TempDir
	private Path folder;

	private boolean isReally(FileType type, byte[] content) throws IOException {
		return FileInspector.isReally(type, Files.write(folder.resolve("file"), content));
	}

	/** Each kind is recognised, and only as itself. */
	@ParameterizedTest
	@EnumSource
	void aFileIsOnlyWhatItsContentSays(FileType type) throws IOException {
		for (FileType claimed : FileType.values()) {
			assertThat(isReally(claimed, SampleFiles.of(type))).as("%s as %s", type, claimed).isEqualTo(claimed == type);
		}
	}

	@ParameterizedTest
	@EnumSource
	void pagesProgramsAndArchivesAreNoDocuments(FileType claimed) throws IOException {
		assertThat(isReally(claimed, SampleFiles.text("<html><script>alert(1)</script></html>"))).isFalse();
		assertThat(isReally(claimed, SampleFiles.text("MZ\u0000\u0001program"))).isFalse();
		assertThat(isReally(claimed, SampleFiles.zip("readme.txt"))).isFalse();
		assertThat(isReally(claimed, SampleFiles.text("PK\u0003\u0004 broken"))).isFalse();
		assertThat(isReally(claimed, SampleFiles.ole("PowerPoint Document", 0))).isFalse();
		assertThat(isReally(claimed, new byte[] { 1 })).isFalse();
	}

	@Test
	void officeFilesWithMacrosAreRefused() throws IOException {
		assertThat(isReally(FileType.DOCX, SampleFiles.zip("[Content_Types].xml", "word/document.xml", "word/vbaProject.bin"))).isFalse();
		assertThat(isReally(FileType.XLSX, SampleFiles.zip("[Content_Types].xml", "xl/workbook.xml", "xl/vbaProject.bin"))).isFalse();
	}

	/** The name of the part may lie anywhere, also across two of the pieces the file is read in (64 KB). */
	@ParameterizedTest
	@ValueSource(ints = { 1_000, 65_520, 65_528, 65_535, 131_050, 300_000 })
	void theContentOfOldOfficeFilesIsFoundAnywhere(int before) throws IOException {
		assertThat(isReally(FileType.DOC, SampleFiles.ole("WordDocument", before))).isTrue();
		assertThat(isReally(FileType.XLS, SampleFiles.ole("Workbook", before))).isTrue();
		assertThat(isReally(FileType.XLS, SampleFiles.ole("Book", before))).isTrue();
	}

	@Test
	void aPdfMayStartWithAFewOtherBytes() throws IOException {
		assertThat(isReally(FileType.PDF, SampleFiles.text("\r\n\r\n%PDF-1.4"))).isTrue();
		assertThat(isReally(FileType.PDF, SampleFiles.text("x".repeat(2000) + "%PDF-1.4"))).isFalse();
	}
}
