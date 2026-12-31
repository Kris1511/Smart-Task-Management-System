package com.taskflow.common.web;

import java.time.DateTimeException;
import java.time.ZoneId;

import com.taskflow.common.error.Exceptions.BadRequestException;

/** The {@code tz} parameter: the reader's time zone. */
public final class TimeZones {

	private TimeZones() {
	}

	/** Parses an IANA zone such as "Asia/Kolkata"; blank means UTC. */
	public static ZoneId parse(String tz) {
		if (tz == null || tz.isBlank()) {
			return ZoneId.of("UTC");
		}
		if (tz.length() > 64) {
			throw new BadRequestException("tz must be an IANA time zone such as Europe/London.");
		}
		try {
			return ZoneId.of(tz.trim());
		} catch (DateTimeException e) {
			throw new BadRequestException("tz must be an IANA time zone such as Europe/London.");
		}
	}
}
