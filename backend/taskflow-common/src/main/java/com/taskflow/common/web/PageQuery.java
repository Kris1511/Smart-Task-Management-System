package com.taskflow.common.web;

import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import com.taskflow.common.error.Exceptions.BadRequestException;

/** Shared, safe handling of list parameters: paging bounds, whitelisted sorting and LIKE escaping. */
public final class PageQuery {

	public static final int MAX_PAGE_SIZE = 100;

	private static final Map<String, Sort.Direction> DIRECTIONS = Map.of("asc", Sort.Direction.ASC, "desc",
			Sort.Direction.DESC);

	private PageQuery() {
	}

	/**
	 * Builds a page request. {@code sort} is {@code "property"} or {@code "property,asc|desc"}; only
	 * {@code sortable} properties are accepted. An {@code id} tiebreak keeps paging stable.
	 */
	public static PageRequest of(int page, int size, String sort, Set<String> sortable, Sort defaultSort) {
		return of(page, size, sort, sortable.stream().collect(Collectors.toMap(Function.identity(), Function.identity())),
				defaultSort);
	}

	/**
	 * As {@link #of(int, int, String, Set, Sort)}, but {@code sortable} maps each API sort name to the entity
	 * property that implements it (e.g. {@code priority} → {@code priorityRank}).
	 */
	public static PageRequest of(int page, int size, String sort, Map<String, String> sortable, Sort defaultSort) {
		if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
			throw new BadRequestException("page must be ≥ 0 and size between 1 and " + MAX_PAGE_SIZE + ".");
		}
		return PageRequest.of(page, size, parseSort(sort, sortable, defaultSort).and(Sort.by("id")));
	}

	static Sort parseSort(String sort, Map<String, String> sortable, Sort defaultSort) {
		if (sort == null || sort.isBlank()) {
			return defaultSort;
		}
		String[] parts = sort.split(",", 2);
		String name = parts[0].trim();
		String property = sortable.get(name);
		if (property == null) {
			throw new BadRequestException("Cannot sort by '" + name + "'.");
		}
		Sort.Direction direction = parts.length > 1
				? DIRECTIONS.get(parts[1].trim().toLowerCase(Locale.ROOT))
				: Sort.Direction.ASC;
		if (direction == null) {
			throw new BadRequestException("Sort direction must be 'asc' or 'desc'.");
		}
		return Sort.by(direction, property);
	}

	/** Lower-case "contains" LIKE pattern with {@code \} escaping, so "50%" matches literally; null if blank. */
	public static String likePattern(String query) {
		if (query == null || query.isBlank()) {
			return null;
		}
		String escaped = query.trim().toLowerCase(Locale.ROOT)
				.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
		return "%" + escaped + "%";
	}
}
