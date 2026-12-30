package com.taskflow.task.entity;

import java.time.LocalDate;
import java.util.Objects;
import java.util.Optional;

/**
 * The dates {@code start}, {@code start + interval}, {@code start + 2 × interval}, … up to {@code end} (inclusive; null =
 * no end). Every date is counted from the start, so "monthly from 31 January" is 28 February, then 31 March again.
 */
public record Recurrence(RecurrenceFrequency frequency, int interval, LocalDate start, LocalDate end) {

	public Recurrence {
		Objects.requireNonNull(frequency);
		Objects.requireNonNull(start);
		if (interval < 1) {
			throw new IllegalArgumentException("interval must be at least 1");
		}
	}

	/** The first date that is not before {@code day}, if the end does not come first. */
	public Optional<LocalDate> onOrAfter(LocalDate day) {
		LocalDate date = start;
		if (day.isAfter(start)) {
			// Whole units that fit, rounded down, so this never starts behind the date looked for.
			long step = frequency.unit().between(start, day) / interval;
			date = at(step);
			while (date.isBefore(day)) {
				date = at(++step);
			}
		}
		return end != null && date.isAfter(end) ? Optional.empty() : Optional.of(date);
	}

	private LocalDate at(long step) {
		return start.plus(step * interval, frequency.unit());
	}
}
