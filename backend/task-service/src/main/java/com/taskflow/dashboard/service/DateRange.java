package com.taskflow.dashboard.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

import com.taskflow.common.error.Exceptions.BadRequestException;

/**
 * Inclusive local dates {@code from}–{@code to} in the viewer's zone, and the instants that bound them
 * ({@code start} = local midnight of {@code from}, {@code end} = local midnight after {@code to}).
 */
public record DateRange(LocalDate from, LocalDate to, ZoneId zone, Instant start, Instant end) {

	public static final int MAX_DAYS = 366;

	/** A missing {@code to} is today; a missing {@code from} is {@code defaultDays} before {@code to}. */
	public static DateRange resolve(LocalDate from, LocalDate to, ZoneId zone, Clock clock, int defaultDays) {
		LocalDate end = to != null ? to : Instant.now(clock).atZone(zone).toLocalDate();
		LocalDate begin = from != null ? from : end.minusDays(defaultDays - 1L);
		if (begin.isAfter(end)) {
			throw new BadRequestException("from must be on or before to.");
		}
		if (days(begin, end) > MAX_DAYS) {
			throw new BadRequestException("The period can be at most " + MAX_DAYS + " days.");
		}
		return new DateRange(begin, end, zone, begin.atStartOfDay(zone).toInstant(),
				end.plusDays(1).atStartOfDay(zone).toInstant());
	}

	/** The period of the same number of days that ends the day before this one. */
	public DateRange before() {
		LocalDate begin = from.minusDays(days());
		return new DateRange(begin, from.minusDays(1), zone, begin.atStartOfDay(zone).toInstant(), start);
	}

	public long days() {
		return days(from, to);
	}

	private static long days(LocalDate from, LocalDate to) {
		return ChronoUnit.DAYS.between(from, to) + 1;
	}

	public LocalDate localDate(Instant instant) {
		return instant.atZone(zone).toLocalDate();
	}
}
