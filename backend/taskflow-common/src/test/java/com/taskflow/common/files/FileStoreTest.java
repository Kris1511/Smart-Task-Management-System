package com.taskflow.common.files;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionSynchronizationUtils;
import org.springframework.util.unit.DataSize;

import com.taskflow.common.error.Exceptions.BadRequestException;
import com.taskflow.common.error.Exceptions.InsufficientStorageException;
import com.taskflow.common.error.Exceptions.NotFoundException;

class FileStoreTest {

	@TempDir
	private Path folder;

	private FileStore store;

	@BeforeEach
	void open() {
		store = new FileStore(new FileProperties(folder, DataSize.ofBytes(0), 50));
		TransactionSynchronizationManager.initSynchronization();
	}

	@AfterEach
	void close() {
		TransactionSynchronizationManager.clearSynchronization();
	}

	private static MockMultipartFile upload(String name, byte[] content) {
		return new MockMultipartFile("file", name, "text/html", content);
	}

	private static MockMultipartFile pdf(String name) {
		return upload(name, SampleFiles.of(FileType.PDF));
	}

	private List<Path> filesOnDisk() throws IOException {
		try (Stream<Path> all = Files.walk(folder)) {
			return all.filter(Files::isRegularFile).toList();
		}
	}

	private static void commit() {
		TransactionSynchronizationUtils.triggerAfterCommit();
		TransactionSynchronizationUtils.triggerAfterCompletion(TransactionSynchronization.STATUS_COMMITTED);
	}

	@Test
	void aFileIsStoredUnderARandomNameAndCanBeRead() throws IOException {
		StoredFile first = store.store(pdf("Plan.pdf"));
		StoredFile second = store.store(pdf("Plan.pdf"));
		commit();

		assertThat(first.name()).isEqualTo("Plan.pdf");
		assertThat(first.type()).isEqualTo(FileType.PDF);
		assertThat(first.size()).isEqualTo(SampleFiles.of(FileType.PDF).length);
		assertThat(first.key()).matches("[0-9a-f]{2}/[0-9a-f]{32}").isNotEqualTo(second.key());
		assertThat(filesOnDisk()).containsExactlyInAnyOrder(folder.resolve(first.key()), folder.resolve(second.key()));
		assertThat(store.open(first.key()).getContentAsByteArray()).isEqualTo(SampleFiles.of(FileType.PDF));
	}

	@Test
	void nothingStaysOnTheDiskWhenTheChangeFails() throws IOException {
		store.store(pdf("a.pdf"));
		TransactionSynchronizationUtils.triggerAfterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);
		assertThat(filesOnDisk()).isEmpty();
	}

	@Test
	void aFileIsDeletedOnlyOnceTheChangeIsCommitted() throws IOException {
		StoredFile file = store.store(pdf("a.pdf"));
		commit();
		store.deleteAfterCommit(file.key());
		assertThat(filesOnDisk()).hasSize(1);
		commit();
		assertThat(filesOnDisk()).isEmpty();
		assertThatThrownBy(() -> store.open(file.key())).isInstanceOf(NotFoundException.class);
	}

	@Test
	void refusedFilesLeaveNothingBehind() throws IOException {
		assertThatThrownBy(() -> store.store(upload("page.pdf", SampleFiles.text("<html>"))))
				.isInstanceOf(BadRequestException.class).hasMessageContaining("not a valid PDF");
		assertThatThrownBy(() -> store.store(upload("empty.pdf", new byte[0])))
				.isInstanceOf(BadRequestException.class).hasMessageContaining("empty");
		assertThat(filesOnDisk()).isEmpty();
	}

	@Test
	void uploadsAreRefusedWhenTheDiskIsNearlyFull() throws IOException {
		FileStore full = new FileStore(new FileProperties(folder, DataSize.ofTerabytes(1_000_000), 50));
		assertThatThrownBy(() -> full.store(pdf("a.pdf"))).isInstanceOf(InsufficientStorageException.class);
		assertThat(filesOnDisk()).isEmpty();
	}

	@ParameterizedTest
	@ValueSource(strings = { "page.html", "program.exe", "macro.docm", "picture.svg", "plan.pdf.exe", "archive.zip" })
	void otherKindsOfFilesAreRefused(String name) {
		assertThatThrownBy(() -> store.store(pdf(name))).isInstanceOf(BadRequestException.class).hasMessageContaining("not allowed");
	}

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = { "", " ", "noending", ".pdf", "ends.", "folder.pdf/" })
	void aNameWithAnEndingIsRequired(String name) {
		assertThatThrownBy(() -> FileStore.cleanName(name)).isInstanceOf(BadRequestException.class);
	}

	@ParameterizedTest
	@CsvSource({
			"../../etc/plan.pdf, plan.pdf", "C:\\Users\\me\\plan.pdf, plan.pdf", "..\\..\\plan.pdf, plan.pdf",
			"' Plan 2026 .pdf ', Plan 2026 .pdf", "Größe – 日本.PDF, Größe – 日本.PDF", "a<b>\"c|d?.pdf, abcd.pdf" })
	void onlyThePlainNameIsKept(String original, String expected) {
		assertThat(FileStore.cleanName(original)).isEqualTo(expected);
	}

	@Test
	void hiddenCharactersAreRemovedAndLongNamesShortened() {
		// A right-to-left mark could make "fdp.exe" look like "exe.pdf"; a line break could add a header.
		assertThat(FileStore.cleanName("a\u202Eb\r\nc\u0000.pdf")).isEqualTo("abc.pdf");
		assertThat(FileStore.cleanName("x".repeat(500) + ".pdf")).hasSize(FileStore.MAX_NAME).endsWith("x.pdf");
		assertThat(FileStore.cleanName("😀".repeat(300) + ".pdf")).hasSizeLessThanOrEqualTo(FileStore.MAX_NAME).endsWith("😀.pdf");
	}

	@ParameterizedTest
	@ValueSource(strings = { "../secret", "ab/../../secret", "incoming/x", "" })
	void onlyStorageKeysAreOpened(String key) {
		assertThatThrownBy(() -> store.open(key)).isInstanceOf(IllegalArgumentException.class);
	}
}
