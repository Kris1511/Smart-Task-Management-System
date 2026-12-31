package com.taskflow.common.report;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.dhatim.fastexcel.Workbook;
import org.dhatim.fastexcel.Worksheet;
import org.springframework.util.StreamUtils;

import com.taskflow.common.report.ReportDocument.Column;
import com.taskflow.common.report.ReportDocument.Fact;
import com.taskflow.common.report.ReportDocument.Table;
import com.taskflow.common.report.ReportDocument.Type;

/**
 * An Excel file: a sheet with the facts, then one sheet per table with the column titles in the first row, so that it can be
 * sorted and filtered at once. Numbers and dates are real ones, not text. Text stays text: Excel never runs a cell of this
 * file as a formula. Rows are written as they come, so a long report needs little memory.
 */
final class ExcelReportWriter {

	private static final int ROWS_IN_MEMORY = 500;
	private static final double SECONDS_PER_HOUR = 3600;
	private static final String INK = "1C1C1C";

	private ExcelReportWriter() {
	}

	static void write(ReportDocument document, OutputStream out) throws IOException {
		Workbook workbook = new Workbook(StreamUtils.nonClosing(out), "TaskFlow", "1.0");
		summary(workbook.newWorksheet("Summary"), document);
		for (Table table : document.tables()) {
			table(workbook.newWorksheet(table.title()), table);
		}
		workbook.finish();
	}

	private static void summary(Worksheet sheet, ReportDocument document) throws IOException {
		sheet.width(0, 34);
		sheet.width(1, 60);
		sheet.inlineString(0, 0, document.title());
		sheet.style(0, 0).bold().fontSize(14).set();
		int row = 2;
		for (Fact fact : document.facts()) {
			sheet.inlineString(row, 0, fact.label());
			sheet.style(row, 0).bold().set();
			if (fact.value() instanceof Number number) {
				sheet.value(row, 1, number);
				sheet.style(row, 1).format(number instanceof Double ? "#,##0.0#" : "#,##0").horizontalAlignment("left").set();
			} else if (fact.value() != null) {
				sheet.inlineString(row, 1, fact.value().toString());
			}
			row++;
		}
		sheet.finish();
	}

	private static void table(Worksheet sheet, Table table) throws IOException {
		List<Column> columns = table.columns();
		int last = columns.size() - 1;
		for (int c = 0; c <= last; c++) {
			sheet.width(c, columns.get(c).width() + 2);
			sheet.inlineString(0, c, columns.get(c).title());
		}
		sheet.range(0, 0, 0, last).style().bold().fontColor("FFFFFF").fillColor(INK).set();
		sheet.freezePane(0, 1);
		int rows = (int) Math.max(1, table.rowCount());
		sheet.setDimension(0, 0, rows, last); // some programs read only what the file says there is
		sheet.setAutoFilter(0, 0, rows, last);
		sheet.pageOrientation("landscape");
		sheet.fitToWidth((short) 1);
		sheet.fitToHeight((short) 0);
		sheet.repeatRows(0);

		int[] row = { 0 };
		try {
			table.rows().writeTo(cells -> {
				row[0]++;
				for (int c = 0; c <= last; c++) {
					cell(sheet, row[0], c, columns.get(c).type(), cells[c]);
				}
				if (row[0] % ROWS_IN_MEMORY == 0) {
					flush(sheet);
				}
			});
		} catch (UncheckedIOException e) {
			throw e.getCause();
		}
		sheet.finish();
	}

	private static void cell(Worksheet sheet, int row, int column, Type type, Object value) {
		if (value == null) {
			return;
		}
		switch (type) {
			case TEXT -> sheet.inlineString(row, column, value.toString());
			case WHOLE_NUMBER -> number(sheet, row, column, (Number) value, "#,##0");
			case DECIMAL -> number(sheet, row, column, (Number) value, "#,##0.0");
			case HOURS -> number(sheet, row, column, ((Number) value).longValue() / SECONDS_PER_HOUR, "#,##0.00");
			case PERCENT -> number(sheet, row, column, (Number) value, "0%");
			case DATE -> {
				sheet.value(row, column, (LocalDate) value);
				sheet.style(row, column).format("yyyy-mm-dd").set();
			}
			case DATE_TIME -> {
				sheet.value(row, column, (LocalDateTime) value);
				sheet.style(row, column).format("yyyy-mm-dd hh:mm").set();
			}
		}
	}

	private static void number(Worksheet sheet, int row, int column, Number value, String format) {
		sheet.value(row, column, value);
		sheet.style(row, column).format(format).set();
	}

	private static void flush(Worksheet sheet) {
		try {
			sheet.flush();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
