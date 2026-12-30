package com.taskflow.task.service;

import static com.taskflow.task.entity.RecurrenceFrequency.DAILY;
import static com.taskflow.task.entity.RecurrenceFrequency.MONTHLY;
import static com.taskflow.task.entity.RecurrenceFrequency.WEEKLY;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import com.taskflow.task.entity.Recurrence;
import com.taskflow.task.entity.RecurrenceFrequency;
import com.taskflow.task.entity.RecurringTask;
import com.taskflow.task.entity.RecurringTaskStatus;

/** On which dates a rule creates a task, and at which moment. */
class RecurringDatesTest {

	private static LocalDate date(String iso) {
		return LocalDate.parse(iso);
	}

	private static List<String> first(int count, Recurrence recurrence) {
		List<String> dates = new ArrayList<>();
		Optional<LocalDate> date = recurrence.onOrAfter(recurrence.start());
		while (date.isPresent() && dates.size() < count) {
			dates.add(date.get().toString());
			date = recurrence.onOrAfter(date.get().plusDays(1));
		}
		return dates;
	}

	@Test
	void repeatsEveryNthDayWeekOrMonthFromTheStart() {
		assertThat(first(3, new Recurrence(DAILY, 1, date("2027-02-27"), null)))
				.containsExactly("2027-02-27", "2027-02-28", "2027-03-01");
		assertThat(first(3, new Recurrence(DAILY, 10, date("2027-01-25"), null)))
				.containsExactly("2027-01-25", "2027-02-04", "2027-02-14");
		assertThat(first(3, new Recurrence(WEEKLY, 2, date("2027-01-04"), null)))
				.containsExactly("2027-01-04", "2027-01-18", "2027-02-01");
	}

	@Test
	void aMonthWithoutThatDayUsesItsLastDayAndLaterMonthsAreNotAffected() {
		assertThat(first(5, new Recurrence(MONTHLY, 1, date("2028-01-31"), null)))
				.containsExactly("2028-01-31", "2028-02-29", "2028-03-31", "2028-04-30", "2028-05-31");
		assertThat(first(3, new Recurrence(MONTHLY, 12, date("2028-02-29"), null)))
				.containsExactly("2028-02-29", "2029-02-28", "2030-02-28");
	}

	@Test
	void theEndDateIsIncluded() {
		assertThat(first(9, new Recurrence(WEEKLY, 1, date("2027-01-04"), date("2027-01-18"))))
				.containsExactly("2027-01-04", "2027-01-11", "2027-01-18");
	}

	/** Compares the calculation with simply counting up, for every day of three years. */
	@Test
	void findsTheNextDateFromAnyDay() {
		LocalDate start = date("2027-01-31");
		for (RecurrenceFrequency frequency : RecurrenceFrequency.values()) {
			for (int interval : new int[] { 1, 2, 3, 7 }) {
				Recurrence recurrence = new Recurrence(frequency, interval, start, null);
				LocalDate expected = start;
				int step = 0;
				for (LocalDate day = start.minusDays(3); day.isBefore(start.plusYears(3)); day = day.plusDays(1)) {
					while (expected.isBefore(day)) {
						step += interval;
						expected = switch (frequency) {
							case DAILY -> start.plusDays(step);
							case WEEKLY -> start.plusWeeks(step);
							case MONTHLY -> start.plusMonths(step);
						};
					}
					assertThat(recurrence.onOrAfter(day)).as("%s %s from %s", frequency, interval, day).contains(expected);
				}
			}
		}
	}

	@Test
	void afterAnInterruptionOnlyWhatIsStillUsefulIsCreated() {
		Recurrence daily = new Recurrence(DAILY, 1, date("2027-01-01"), null);
		LocalDate today = date("2027-01-10");
		// Five days missed: only today's task.
		assertThat(RecurringTaskGenerator.datesToCreate(daily, date("2027-01-06"), today, today)).containsExactly(today);
		// With three days in advance, those too.
		assertThat(RecurringTaskGenerator.datesToCreate(daily, date("2027-01-06"), today, today.plusDays(2)))
				.containsExactly(today, today.plusDays(1), today.plusDays(2));

		// A weekly task that nothing replaces yet is still created, late; older ones are not.
		Recurrence weekly = new Recurrence(WEEKLY, 1, date("2026-12-23"), null);
		assertThat(RecurringTaskGenerator.datesToCreate(weekly, date("2026-12-23"), today, today))
				.containsExactly(date("2027-01-06"));
	}

	@Test
	void aDayBeginsAtMidnightInTheTimeZoneOfTheRule() {
		RecurringTask rule = new RecurringTask(1, 1);
		rule.setSchedule(new Recurrence(DAILY, 1, date("2027-07-01"), date("2027-07-02")), ZoneId.of("Asia/Kolkata"), 0);
		rule.continueFrom(date("2027-07-01"));
		assertThat(rule.getNextRunAt()).isEqualTo(Instant.parse("2027-06-30T18:30:00Z"));

		rule.setSchedule(new Recurrence(DAILY, 1, date("2027-07-01"), date("2027-07-02")), ZoneId.of("America/New_York"), 1);
		rule.continueFrom(date("2027-07-01"));
		assertThat(rule.getNextRunAt()).isEqualTo(Instant.parse("2027-06-30T04:00:00Z"));

		rule.continueFrom(date("2027-07-03"));
		assertThat(rule.getStatus()).isEqualTo(RecurringTaskStatus.ENDED);
		assertThat(rule.getNextRunAt()).isNull();
	}
}
