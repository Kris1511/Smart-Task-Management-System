package com.taskflow.task.service;

import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.taskflow.auth.api.UserSummary;
import com.taskflow.task.entity.CommentMention;

/** Finds {@code @Full Name} in a comment. Accounts have no user name, so the full name is what people type. */
final class Mentions {

	private Mentions() {
	}

	/**
	 * Who among {@code people} the text addresses. Upper and lower case do not matter. Where one name continues another
	 * ("@Ann Lee" and "@Ann Leeds"), the longer one counts; two people with the same name are both meant.
	 */
	static List<CommentMention> in(String text, Collection<UserSummary> people) {
		List<UserSummary> longestFirst = people.stream()
				.sorted(Comparator.comparingInt((UserSummary p) -> p.fullName().length()).reversed()).toList();
		Map<Long, CommentMention> found = new LinkedHashMap<>();
		for (int at = text.indexOf('@'); at >= 0; at = text.indexOf('@', at + 1)) {
			if (at > 0 && Character.isLetterOrDigit(text.codePointBefore(at))) {
				continue; // an email address
			}
			int start = at + 1;
			int matched = 0;
			for (UserSummary person : longestFirst) {
				String name = person.fullName();
				if (name.length() < matched) {
					break;
				}
				if (!name.isEmpty() && text.regionMatches(true, start, name, 0, name.length()) && endsAt(text, start + name.length())) {
					matched = name.length();
					found.putIfAbsent(person.id(), new CommentMention(person.id(), text.substring(start, start + matched)));
				}
			}
		}
		return List.copyOf(found.values());
	}

	private static boolean endsAt(String text, int end) {
		return end == text.length() || !Character.isLetterOrDigit(text.codePointAt(end));
	}
}
