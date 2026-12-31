package com.taskflow.common;

import java.util.Locale;

public final class Texts {

	private Texts() {
	}

	/** The text if it fits, or else its start with "…", together at most {@code max} characters. */
	public static String shorten(String text, int max) {
		if (text == null || text.length() <= max) {
			return text;
		}
		int end = max - 1;
		if (Character.isHighSurrogate(text.charAt(end - 1))) {
			end--; // never split a surrogate pair (emoji)
		}
		return text.substring(0, end).stripTrailing() + "…";
	}

	/** The name of a constant as a person reads it: "IN_PROGRESS" → "In progress", "TODO" → "To do". */
	public static String label(String constant) {
		return constant.equals("TODO") ? "To do" : constant.charAt(0) + constant.substring(1).toLowerCase(Locale.ROOT).replace('_', ' ');
	}
}
