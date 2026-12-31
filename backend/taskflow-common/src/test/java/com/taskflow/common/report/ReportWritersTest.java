package com.taskflow.common.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import org.dhatim.fastexcel.reader.Cell;
import org.dhatim.fastexcel.reader.CellType;
import org.dhatim.fastexcel.reader.ReadableWorkbook;
import org.dhatim.fastexcel.reader.Row;
import org.dhatim.fastexcel.reader.Sheet;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;

import com.taskflow.common.error.Exceptions.BadRequestException;
import com.taskflow.common.report.ReportDocument.Column;
import com.taskflow.common.report.ReportDocument.Fact;
import com.taskflow.common.report.ReportDocument.Table;

class ReportWritersTest {

	private static final List<Column> COLUMNS = List.of(Column.text("Task", 40), Column.number("Open"), Column.decimal("Days"),
			Column.hours("Hours"), Column.percent("Progress"), Column.date("Start"), Column.dateTime("Due"));

	private static ReportDocument report(List<Object[]> rows) {
		return new ReportDocument("taskflow-test_2026-12-01_2026-12-31", "Test report",
				List.of(new Fact("Period", "1 Dec 2026 – 31 Dec 2026"), new Fact("Tasks", 1234L), new Fact("Average days", 2.5)),
				List.of(Table.of("Tasks", COLUMNS, rows), Table.of("Nothing", List.of(Column.text("Name", 10)), List.of())));
	}

	private static Object[] row(String title) {
		return new Object[] { title, 1234L, 2.5, 5400L, 0.256, LocalDate.of(2026, 12, 1), LocalDateTime.of(2026, 12, 31, 23, 59) };
	}

	private static List<Object[]> rows(String... titles) {
		return Stream.of(titles).map(ReportWritersTest::row).toList();
	}

	private static byte[] write(ReportFormat format, ReportDocument report) throws IOException {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		format.write(report, out);
		return out.toByteArray();
	}

	private static List<Row> sheet(ReadableWorkbook workbook, String name) throws IOException {
		Sheet sheet = workbook.findSheet(name).orElseThrow();
		return sheet.read();
	}

	private static byte[] zipEntry(byte[] zip, String name) throws IOException {
		try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
			for (ZipEntry entry = in.getNextEntry(); entry != null; entry = in.getNextEntry()) {
				if (entry.getName().equals(name)) {
					return in.readAllBytes();
				}
			}
			throw new AssertionError(name + " is missing");
		}
	}

	private static String pdfText(byte[] pdf) throws IOException {
		PdfReader reader = new PdfReader(pdf);
		StringBuilder text = new StringBuilder();
		for (int page = 1; page <= reader.getNumberOfPages(); page++) {
			text.append(new PdfTextExtractor(reader).getTextFromPage(page)).append('\n');
		}
		return text.toString();
	}

	@Test
	void excelHasRealNumbersAndDates() throws Exception {
		byte[] file = write(ReportFormat.XLSX, report(List.of(row("First"), new Object[] { "Empty", null, null, null, null, null, null })));
		try (ReadableWorkbook workbook = new ReadableWorkbook(new ByteArrayInputStream(file))) {
			assertThat(workbook.getSheets().map(Sheet::getName)).containsExactly("Summary", "Tasks", "Nothing");

			List<Row> summary = sheet(workbook, "Summary");
			assertThat(summary.get(0).getCellText(0)).isEqualTo("Test report");
			assertThat(summary.get(1).getCellText(1)).isEqualTo("1 Dec 2026 – 31 Dec 2026");
			assertThat(summary.get(2).getCellAsNumber(1)).contains(new BigDecimal("1234"));

			List<Row> tasks = sheet(workbook, "Tasks");
			assertThat(tasks.get(0).stream().map(Cell::getText)).containsExactly("Task", "Open", "Days", "Hours", "Progress", "Start", "Due");
			Row first = tasks.get(1);
			assertThat(first.getCellAsNumber(1)).contains(new BigDecimal("1234"));
			assertThat(first.getCellAsNumber(3)).contains(new BigDecimal("1.5"));
			assertThat(first.getCellAsNumber(4)).contains(new BigDecimal("0.256"));
			assertThat(first.getCellAsDate(5)).contains(LocalDate.of(2026, 12, 1).atStartOfDay());
			assertThat(first.getCellAsDate(6)).contains(LocalDateTime.of(2026, 12, 31, 23, 59));
			assertThat(tasks.get(2).getCellText(0)).isEqualTo("Empty");
			assertThat(tasks).hasSize(3);
			assertThat(sheet(workbook, "Nothing")).hasSize(1);
		}
	}

	@Test
	void textIsNeverAFormulaAndAnyLetterIsKept() throws Exception {
		List<String> titles = List.of("=HYPERLINK(\"http://evil.test\")", "+1", "@cmd", "<b>&\"'</b>", "பணி 任务 🚀", "a\nb");
		byte[] file = write(ReportFormat.XLSX, report(rows(titles.toArray(String[]::new))));
		try (ReadableWorkbook workbook = new ReadableWorkbook(new ByteArrayInputStream(file))) {
			List<Row> rows = sheet(workbook, "Tasks");
			for (int i = 0; i < titles.size(); i++) {
				Cell cell = rows.get(i + 1).getCell(0);
				assertThat(cell.getType()).isEqualTo(CellType.STRING);
				assertThat(cell.getFormula()).isNull();
				assertThat(cell.getText()).isEqualTo(titles.get(i));
			}
		}
		// A character that is not allowed in the file format is left out instead of making the file unreadable.
		byte[] odd = write(ReportFormat.XLSX, report(rows("be\u0007ll \uD83D")));
		try (ReadableWorkbook workbook = new ReadableWorkbook(new ByteArrayInputStream(odd))) {
			assertThat(sheet(workbook, "Tasks").get(1).getCellText(0)).isEqualTo("bell ");
		}
	}

	@Test
	void pdfShowsEverything() throws Exception {
		byte[] file = write(ReportFormat.PDF, report(rows("Prüfung für Łukasz", "Отчёт")));
		assertThat(new String(file, 0, 5)).isEqualTo("%PDF-");
		String text = pdfText(file);
		assertThat(text).contains("Test report", "1 Dec 2026 – 31 Dec 2026", "1,234", "2.5", "1.50", "26%", "31 Dec 2026, 23:59",
				"Prüfung für Łukasz", "Отчёт", "Nothing to show.", "Page 1 of", "TaskFlow · Test report");
		assertThat(text).doesNotContain("does not have");
	}

	@Test
	void pdfSaysWhenItsFontLacksALetter() throws Exception {
		assertThat(pdfText(write(ReportFormat.PDF, report(rows("Ship 任务 now"))))).contains("Ship ?? now", "does not have");
	}

	@Test
	void longReportsRepeatTheColumnTitlesOnEveryPage() throws Exception {
		List<Object[]> rows = Stream.iterate(1, i -> i <= 700, i -> i + 1).map(i -> row("Task no " + i + ";")).toList();
		byte[] file = write(ReportFormat.PDF, report(rows));
		PdfReader reader = new PdfReader(file);
		int pages = reader.getNumberOfPages();
		assertThat(pages).isGreaterThan(10);
		for (int page = 1; page < pages; page++) {
			assertThat(new PdfTextExtractor(reader).getTextFromPage(page)).contains("Progress", "Page " + page + " of");
		}
		String text = pdfText(file);
		assertThat(rows).allSatisfy(row -> assertThat(text).contains((String) row[0]));
		assertThat(text.split("Task no 201;", -1)).as("no row twice").hasSize(2);

		byte[] excel = write(ReportFormat.XLSX, report(Stream.iterate(1, i -> i <= 1201, i -> i + 1).map(i -> row("Task no " + i)).toList()));
		try (ReadableWorkbook workbook = new ReadableWorkbook(new ByteArrayInputStream(excel))) {
			assertThat(new String(zipEntry(excel, "xl/worksheets/sheet2.xml"), StandardCharsets.UTF_8))
					.contains("<dimension ref=\"A1:G1202\"/>");
			assertThat(sheet(workbook, "Tasks")).hasSize(1202).last().satisfies(r -> assertThat(r.getCellText(0)).isEqualTo("Task no 1201"));
		}
	}

	@Test
	void theCallersStreamStaysOpen() throws Exception {
		for (ReportFormat format : ReportFormat.values()) {
			boolean[] closed = { false };
			format.write(report(rows("One")), new OutputStream() {
				@Override
				public void write(int b) {
				}

				@Override
				public void close() {
					closed[0] = true;
				}
			});
			assertThat(closed[0]).as(format.name()).isFalse();
		}
	}

	@Test
	void downloadIsAnAttachmentAndLeavesNoFileBehind() throws Exception {
		long before = leftovers();
		MockHttpServletResponse response = new MockHttpServletResponse();
		ReportDownload.send(report(rows("One")), ReportFormat.of("pdf"), response);
		assertThat(response.getContentType()).isEqualTo("application/pdf");
		assertThat(response.getHeader("Content-Disposition"))
				.isEqualTo("attachment; filename=\"taskflow-test_2026-12-01_2026-12-31.pdf\"");
		assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
		assertThat(response.getContentLengthLong()).isEqualTo(response.getContentAsByteArray().length);

		MockHttpServletResponse failed = new MockHttpServletResponse();
		ReportDocument broken = new ReportDocument("x", "Broken", List.of(), List.of(new Table("Rows", COLUMNS, 2, out -> {
			out.row(row("One"));
			throw new IllegalStateException("the database went away");
		})));
		for (ReportFormat format : ReportFormat.values()) {
			assertThatThrownBy(() -> ReportDownload.send(broken, format, failed)).hasMessage("the database went away");
		}
		assertThat(failed.getContentAsByteArray()).as("nothing was sent yet").isEmpty();
		assertThat(failed.getHeaderNames()).isEmpty();
		assertThat(leftovers()).isEqualTo(before);
	}

	private static long leftovers() throws IOException {
		try (Stream<Path> files = Files.list(Path.of(System.getProperty("java.io.tmpdir")))) {
			return files.filter(f -> f.getFileName().toString().startsWith("taskflow-report-")).count();
		}
	}

	@Test
	void tooManyRowsAreRefusedBeforeAnythingIsRead() {
		Table huge = new Table("Rows", COLUMNS, 5_001, out -> {
			throw new AssertionError("must not be read");
		});
		ReportDocument report = new ReportDocument("x", "Huge", List.of(), List.of(huge));
		assertThatThrownBy(() -> ReportDownload.send(report, ReportFormat.PDF, new MockHttpServletResponse()))
				.isInstanceOf(BadRequestException.class).hasMessageContaining("more than 5,000 rows").hasMessageContaining("Excel");
		ReportFormat.XLSX.requireFits(report);
	}
}
