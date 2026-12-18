package com.taskflow.dashboard.service;

import java.nio.charset.StandardCharsets;

/**
 * RFC 4180 CSV with CRLF line ends and a UTF-8 byte-order mark (so spreadsheet apps detect UTF-8).
 * Text that a spreadsheet would run as a formula (starting with = + - @, tab or carriage return) is
 * prefixed with an apostrophe, so a task titled "=HYPERLINK(...)" stays plain text.
 */
final class Csv {

	private final StringBuilder out = new StringBuilder("\uFEFF");

	Csv row(Object... cells) {
		for (int i = 0; i < cells.length; i++) {
			if (i > 0) {
				out.append(',');
			}
			out.append(cell(cells[i]));
		}
		out.append("\r\n");
		return this;
	}

	byte[] bytes() {
		return out.toString().getBytes(StandardCharsets.UTF_8);
	}

	static String cell(Object value) {
		if (value == null) {
			return "";
		}
		if (value instanceof Number || value instanceof Boolean) {
			return value.toString();
		}
		String text = value.toString();
		if (!text.isEmpty() && "=+-@\t\r".indexOf(text.charAt(0)) >= 0) {
			text = "'" + text;
		}
		if (text.indexOf(',') >= 0 || text.indexOf('"') >= 0 || text.indexOf('\n') >= 0 || text.indexOf('\r') >= 0) {
			text = '"' + text.replace("\"", "\"\"") + '"';
		}
		return text;
	}
}
