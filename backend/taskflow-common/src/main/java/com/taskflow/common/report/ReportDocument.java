package com.taskflow.common.report;

import java.util.List;

/**
 * What a downloaded report says, whatever kind of file it becomes: a few facts, then tables. {@link ReportFormat} writes it.
 *
 * @param fileName without extension
 */
public record ReportDocument(String fileName, String title, List<Fact> facts, List<Table> tables) {

	/** @param value text or a number */
	public record Fact(String label, Object value) {
	}

	/**
	 * @param rowCount how many rows there are, so that a file that would be too large is refused before it is written
	 * @param rows     writes them, reading them page by page if there can be many
	 */
	public record Table(String title, List<Column> columns, long rowCount, Rows rows) {

		public static Table of(String title, List<Column> columns, List<Object[]> rows) {
			return new Table(title, columns, rows.size(), out -> rows.forEach(out::row));
		}
	}

	@FunctionalInterface
	public interface Rows {
		void writeTo(RowWriter out);
	}

	/** Takes one value per column; null leaves the cell empty. */
	@FunctionalInterface
	public interface RowWriter {
		void row(Object... cells);
	}

	/** What a column holds, and with it how a value is shown. Times and dates are local ones, already in the reader's zone. */
	public enum Type {
		TEXT, WHOLE_NUMBER, DECIMAL,
		/** Seconds, shown as hours with two decimals. */
		HOURS,
		/** 0.25 is shown as 25%. */
		PERCENT, DATE, DATE_TIME;

		boolean alignedRight() {
			return this == WHOLE_NUMBER || this == DECIMAL || this == HOURS || this == PERCENT;
		}
	}

	/** @param width about how many characters fit */
	public record Column(String title, Type type, int width) {

		public static Column text(String title, int width) {
			return new Column(title, Type.TEXT, width);
		}

		public static Column number(String title) {
			return new Column(title, Type.WHOLE_NUMBER, 12);
		}

		public static Column decimal(String title) {
			return new Column(title, Type.DECIMAL, 12);
		}

		public static Column hours(String title) {
			return new Column(title, Type.HOURS, 12);
		}

		public static Column percent(String title) {
			return new Column(title, Type.PERCENT, 12);
		}

		public static Column date(String title) {
			return new Column(title, Type.DATE, 13);
		}

		public static Column dateTime(String title) {
			return new Column(title, Type.DATE_TIME, 19);
		}
	}

	long rowCount() {
		return tables.stream().mapToLong(Table::rowCount).sum();
	}
}
