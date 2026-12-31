package com.taskflow.testsupport;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import org.dhatim.fastexcel.reader.ReadableWorkbook;
import org.dhatim.fastexcel.reader.Row;
import org.dhatim.fastexcel.reader.Sheet;

/** Reads a downloaded report again. */
public final class DownloadedReport {

	private DownloadedReport() {
	}

	/** Sheet name → rows → the text of the cells; a number as it is stored, an empty cell as "". */
	public static Map<String, List<List<String>>> sheets(byte[] excelFile) throws IOException {
		Map<String, List<List<String>>> sheets = new LinkedHashMap<>();
		try (ReadableWorkbook workbook = new ReadableWorkbook(new ByteArrayInputStream(excelFile))) {
			for (Sheet sheet : workbook.getSheets().toList()) {
				List<Row> rows = sheet.read();
				int columns = rows.isEmpty() ? 0 : rows.get(0).getCellCount();
				sheets.put(sheet.getName(), rows.stream().map(row -> cells(row, Math.max(columns, row.getCellCount()))).toList());
			}
		}
		return sheets;
	}

	private static List<String> cells(Row row, int columns) {
		return IntStream.range(0, columns)
				.mapToObj(c -> row.getOptionalCell(c).map(cell -> cell.getText()).orElse("")).toList();
	}

	/** The facts on the first sheet: label → value. */
	public static Map<String, String> facts(byte[] excelFile) throws IOException {
		Map<String, String> facts = new LinkedHashMap<>();
		sheets(excelFile).get("Summary").stream().skip(1).filter(row -> row.size() > 1).forEach(row -> facts.put(row.get(0), row.get(1)));
		return facts;
	}

	public static String pdfText(byte[] pdfFile) throws IOException {
		PdfReader reader = new PdfReader(pdfFile);
		StringBuilder text = new StringBuilder();
		for (int page = 1; page <= reader.getNumberOfPages(); page++) {
			text.append(new PdfTextExtractor(reader).getTextFromPage(page)).append('\n');
		}
		return text.toString();
	}
}
