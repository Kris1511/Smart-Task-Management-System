package com.taskflow.dashboard.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.taskflow.common.error.Exceptions.BadRequestException;
import com.taskflow.dashboard.dto.AnalyticsDtos.Granularity;
import com.taskflow.dashboard.dto.AnalyticsDtos.TrendPoint;
import com.taskflow.task.api.ProjectTimestamp;

class ReportFormatTest {

	private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-18T20:00:00Z"), ZoneOffset.UTC);

	@Test
	void csvCellsAreQuotedAndFormulasNeutralised() {
		assertThat(Csv.cell(null)).isEmpty();
		assertThat(Csv.cell(42L)).isEqualTo("42");
		assertThat(Csv.cell("plain")).isEqualTo("plain");
		assertThat(Csv.cell("a,b")).isEqualTo("\"a,b\"");
		assertThat(Csv.cell("say \"hi\"")).isEqualTo("\"say \"\"hi\"\"\"");
		assertThat(Csv.cell("two\nlines")).isEqualTo("\"two\nlines\"");
		assertThat(Csv.cell("=1+1")).isEqualTo("'=1+1");
		assertThat(Csv.cell("+SUM(A1)")).isEqualTo("'+SUM(A1)");
		assertThat(Csv.cell("-2")).isEqualTo("'-2");
		assertThat(Csv.cell("@cmd")).isEqualTo("'@cmd");
		assertThat(Csv.cell("\tx")).isEqualTo("'\tx");
	}

	@Test
	void rangeUsesTheViewersToday() {
		// 20:00 UTC is already 19 December in Kolkata.
		DateRange range = DateRange.resolve(null, null, ZoneId.of("Asia/Kolkata"), CLOCK, 30);
		assertThat(range.to()).isEqualTo(LocalDate.of(2026, 12, 19));
		assertThat(range.from()).isEqualTo(LocalDate.of(2026, 11, 20));
		assertThat(range.start()).isEqualTo(Instant.parse("2026-11-19T18:30:00Z"));
		assertThat(range.end()).isEqualTo(Instant.parse("2026-12-19T18:30:00Z"));
		assertThat(range.days()).isEqualTo(30);
	}

	@Test
	void rangeLimits() {
		ZoneId utc = ZoneOffset.UTC;
		LocalDate day = LocalDate.of(2026, 12, 18);
		assertThat(DateRange.resolve(day.minusDays(365), day, utc, CLOCK, 30).days()).isEqualTo(366);
		assertThatThrownBy(() -> DateRange.resolve(day.minusDays(366), day, utc, CLOCK, 30)).isInstanceOf(BadRequestException.class);
		assertThatThrownBy(() -> DateRange.resolve(day, day.minusDays(1), utc, CLOCK, 30)).isInstanceOf(BadRequestException.class);
	}

	@Test
	void weeklyTrendHasAShorterLastBucket() {
		DateRange range = DateRange.resolve(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 10), ZoneOffset.UTC, CLOCK, 30);
		List<TrendPoint> points = AnalyticsService.trend(range, Granularity.WEEK,
				List.of(new ProjectTimestamp(1, Instant.parse("2026-12-01T00:00:00Z")),
						new ProjectTimestamp(1, Instant.parse("2026-12-08T23:59:59Z"))),
				List.of(new ProjectTimestamp(1, Instant.parse("2026-12-10T12:00:00Z"))));
		assertThat(points).containsExactly(
				new TrendPoint(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 7), 1, 0),
				new TrendPoint(LocalDate.of(2026, 12, 8), LocalDate.of(2026, 12, 10), 1, 1));
	}
}
