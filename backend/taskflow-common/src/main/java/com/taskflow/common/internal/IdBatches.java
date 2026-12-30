package com.taskflow.common.internal;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/** Splits long ID lists, so no internal request (or the SQL behind it) grows without limit. */
public final class IdBatches {

	/** The most IDs one internal request may carry. */
	public static final int MAX_IDS = 500;

	private IdBatches() {
	}

	/** The distinct IDs in batches of at most {@value #MAX_IDS}; no batches for no IDs. */
	public static List<List<Long>> of(Collection<Long> ids) {
		List<Long> distinct = ids.stream().distinct().toList();
		List<List<Long>> batches = new ArrayList<>();
		for (int from = 0; from < distinct.size(); from += MAX_IDS) {
			batches.add(distinct.subList(from, Math.min(from + MAX_IDS, distinct.size())));
		}
		return batches;
	}
}
