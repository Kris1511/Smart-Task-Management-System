package com.taskflow.common.report;

import java.awt.Color;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAccessor;
import java.util.List;
import java.util.Locale;

import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.PdfContentByte;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfPageEventHelper;
import com.lowagie.text.pdf.PdfTemplate;
import com.lowagie.text.pdf.PdfWriter;

import com.taskflow.common.report.ReportDocument.Column;
import com.taskflow.common.report.ReportDocument.Fact;
import com.taskflow.common.report.ReportDocument.Table;
import com.taskflow.common.report.ReportDocument.Type;

/**
 * A PDF file to read or print: A4 landscape, the facts first, then the tables, with the column titles and the page number on
 * every page. The font is part of the file. It has Latin, Greek, Cyrillic and Hebrew letters; anything else is shown as "?",
 * and the last page says so.
 */
final class PdfReportWriter {

	private static final int ROWS_IN_MEMORY = 200;
	private static final float MARGIN = 36;
	/** A table starts on the next page if there is no room for its name and a few rows. */
	private static final float SPACE_FOR_A_TABLE = 100;

	private static final Color INK = new Color(0x1c, 0x1c, 0x1c);
	private static final Color MUTED = new Color(0x4c, 0x4c, 0x50);
	private static final Color LINE = new Color(0xd6, 0xd6, 0xd6);

	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);
	private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.ENGLISH);

	/** Loaded with the first PDF. */
	private static final class Fonts {
		private static final BaseFont REGULAR = load("LiberationSans-Regular.ttf");
		private static final BaseFont BOLD = load("LiberationSans-Bold.ttf");

		private static BaseFont load(String name) {
			try (InputStream in = Fonts.class.getResourceAsStream("/liberation/" + name)) {
				return BaseFont.createFont(name, BaseFont.IDENTITY_H, BaseFont.EMBEDDED, true, in.readAllBytes(), null);
			} catch (IOException e) {
				throw new UncheckedIOException(e);
			}
		}
	}

	private final Font title = new Font(Fonts.BOLD, 16, Font.NORMAL, INK);
	private final Font heading = new Font(Fonts.BOLD, 11, Font.NORMAL, INK);
	private final Font label = new Font(Fonts.REGULAR, 9, Font.NORMAL, MUTED);
	private final Font value = new Font(Fonts.REGULAR, 9, Font.NORMAL, INK);
	private final Font columnTitle = new Font(Fonts.BOLD, 7.5f, Font.NORMAL, Color.WHITE);
	private final Font body = new Font(Fonts.REGULAR, 7.5f, Font.NORMAL, INK);
	private final DecimalFormat whole = number("#,##0");
	private final DecimalFormat decimal = number("#,##0.0");
	private final DecimalFormat hours = number("#,##0.00");
	private boolean unknownLetters;

	private PdfReportWriter() {
	}

	static void write(ReportDocument report, OutputStream out) {
		new PdfReportWriter().writeReport(report, out);
	}

	private void writeReport(ReportDocument report, OutputStream out) {
		Document pdf = new Document(PageSize.A4.rotate(), MARGIN, MARGIN, MARGIN, MARGIN + 12);
		PdfWriter writer = PdfWriter.getInstance(pdf, out);
		writer.setCloseStream(false);
		writer.setPageEvent(new PageNumbers(report.title()));
		pdf.addTitle(report.title());
		pdf.addCreator("TaskFlow");
		pdf.setDocumentLanguage("en");
		pdf.open();
		pdf.add(new Paragraph(known(report.title()), title));
		pdf.add(facts(report.facts()));
		for (Table table : report.tables()) {
			if (writer.getVerticalPosition(true) < pdf.bottom() + SPACE_FOR_A_TABLE) {
				pdf.newPage();
			}
			add(pdf, table);
		}
		if (unknownLetters) {
			Paragraph note = new Paragraph("“?” stands for a letter that this file's font does not have. The Excel file has all of them.",
					label);
			note.setSpacingBefore(12);
			pdf.add(note);
		}
		pdf.close();
	}

	private PdfPTable facts(List<Fact> facts) {
		PdfPTable table = new PdfPTable(new float[] { 26, 74 });
		table.setWidthPercentage(100);
		table.setSpacingBefore(8);
		for (Fact fact : facts) {
			table.addCell(plain(new Phrase(known(fact.label()), label)));
			table.addCell(plain(new Phrase(factText(fact.value()), value)));
		}
		return table;
	}

	private String factText(Object value) {
		if (value instanceof Double number) {
			return decimal.format(number);
		}
		return value instanceof Number number ? whole.format(number) : value == null ? "–" : known(value.toString());
	}

	private static PdfPCell plain(Phrase text) {
		PdfPCell cell = new PdfPCell(text);
		cell.setBorder(Rectangle.NO_BORDER);
		cell.setPadding(2);
		cell.setPaddingLeft(0);
		return cell;
	}

	private void add(Document pdf, Table report) {
		Paragraph name = new Paragraph(known(report.title()), heading);
		name.setSpacingBefore(16);
		pdf.add(name);
		if (report.rowCount() == 0) {
			pdf.add(new Paragraph("Nothing to show.", label));
			return;
		}
		List<Column> columns = report.columns();
		PdfPTable table = new PdfPTable(widths(columns));
		table.setWidthPercentage(100);
		table.setSpacingBefore(8);
		table.setHeaderRows(1);
		table.setSplitLate(true);
		table.setComplete(false); // so that rows can be added to the document, and forgotten, before the last one is known
		for (Column column : columns) {
			PdfPCell cell = cell(new Phrase(known(column.title()), columnTitle), column.type());
			cell.setBackgroundColor(INK);
			cell.setBorder(Rectangle.NO_BORDER);
			table.addCell(cell);
		}
		int[] rows = { 0 };
		report.rows().writeTo(cells -> {
			for (int c = 0; c < columns.size(); c++) {
				Type type = columns.get(c).type();
				table.addCell(cell(new Phrase(text(type, cells[c]), body), type));
			}
			if (++rows[0] % ROWS_IN_MEMORY == 0) {
				pdf.add(table);
			}
		});
		table.setComplete(true);
		pdf.add(table);
	}

	private static float[] widths(List<Column> columns) {
		float[] widths = new float[columns.size()];
		for (int c = 0; c < widths.length; c++) {
			widths[c] = columns.get(c).width();
		}
		return widths;
	}

	private static PdfPCell cell(Phrase text, Type type) {
		PdfPCell cell = new PdfPCell(text);
		cell.setBorder(Rectangle.BOTTOM);
		cell.setBorderColor(LINE);
		cell.setBorderWidth(0.5f);
		cell.setPadding(3);
		cell.setPaddingBottom(4);
		cell.setLeading(1.5f, 1);
		if (type.alignedRight()) {
			cell.setHorizontalAlignment(Element.ALIGN_RIGHT);
		}
		return cell;
	}

	private String text(Type type, Object value) {
		if (value == null) {
			return "";
		}
		return switch (type) {
			case TEXT -> known(value.toString());
			case WHOLE_NUMBER -> whole.format(value);
			case DECIMAL -> decimal.format(value);
			case HOURS -> hours.format(((Number) value).longValue() / 3600.0);
			case PERCENT -> Math.round(((Number) value).doubleValue() * 100) + "%";
			case DATE -> DATE.format((TemporalAccessor) value);
			case DATE_TIME -> DATE_TIME.format((TemporalAccessor) value);
		};
	}

	/** The text with "?" for every letter the font lacks; the library would leave it out without a word. */
	private String known(String text) {
		StringBuilder result = new StringBuilder(text.length());
		text.codePoints().forEach(c -> {
			if (Character.isWhitespace(c) || Character.isISOControl(c)) {
				result.append(' ');
			} else if (Fonts.REGULAR.charExists(c)) {
				result.appendCodePoint(c);
			} else {
				unknownLetters = true;
				result.append('?');
			}
		});
		return result.toString();
	}

	private static DecimalFormat number(String pattern) {
		return new DecimalFormat(pattern, DecimalFormatSymbols.getInstance(Locale.ENGLISH));
	}

	/** "Project progress … Page 2 of 7" at the bottom. The number of pages is filled in at the end. */
	private final class PageNumbers extends PdfPageEventHelper {

		private static final float SIZE = 8;

		private final String title;
		private PdfTemplate total;

		private PageNumbers(String title) {
			this.title = "TaskFlow · " + title;
		}

		@Override
		public void onOpenDocument(PdfWriter writer, Document document) {
			total = writer.getDirectContent().createTemplate(40, 12);
		}

		@Override
		public void onEndPage(PdfWriter writer, Document document) {
			PdfContentByte page = writer.getDirectContent();
			float y = document.bottom() - 18;
			String number = "Page " + writer.getPageNumber() + " of ";
			float width = Fonts.REGULAR.getWidthPoint(number, SIZE);
			page.beginText();
			page.setFontAndSize(Fonts.REGULAR, SIZE);
			page.setColorFill(MUTED);
			page.showTextAligned(Element.ALIGN_LEFT, known(title), document.left(), y, 0);
			page.showTextAligned(Element.ALIGN_LEFT, number, document.right() - width - 20, y, 0);
			page.endText();
			page.addTemplate(total, document.right() - 20, y);
		}

		@Override
		public void onCloseDocument(PdfWriter writer, Document document) {
			total.beginText();
			total.setFontAndSize(Fonts.REGULAR, SIZE);
			total.setColorFill(MUTED);
			total.showText(String.valueOf(writer.getPageNumber() - 1));
			total.endText();
		}
	}
}
