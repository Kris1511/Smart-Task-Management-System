package com.taskflow.audit;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;

import com.taskflow.audit.AuditDtos.AuditEntry;
import com.taskflow.audit.AuditDtos.Person;
import com.taskflow.audit.AuditLogService.AuditFilter;
import com.taskflow.common.Texts;
import com.taskflow.common.audit.AuditAction;
import com.taskflow.common.report.ReportDocument;
import com.taskflow.common.report.ReportDocument.Column;
import com.taskflow.common.report.ReportDocument.Fact;
import com.taskflow.common.report.ReportDocument.Table;
import com.taskflow.common.security.CurrentUser;
import com.taskflow.project.api.ProjectDirectory;
import com.taskflow.project.api.ProjectRef;

/** The audit log as a report to download: the entries of a search, all of them, newest first. */
@Service
public class AuditReport {

	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);
	private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.ENGLISH);

	private static final List<Column> COLUMNS = List.of(Column.dateTime("When"), Column.text("Who", 20), Column.text("What", 24),
			Column.text("About", 9), Column.text("Name", 34), Column.text("Affected person", 20), Column.text("Before", 20),
			Column.text("After", 20), Column.text("Request ID", 20));

	private final AuditLogService audit;
	private final ProjectDirectory projects;
	private final Clock clock;

	AuditReport(AuditLogService audit, ProjectDirectory projects, Clock clock) {
		this.audit = audit;
		this.projects = projects;
		this.clock = clock;
	}

	public ReportDocument document(AuditFilter filter, ZoneId zone, CurrentUser actor) {
		Instant now = Instant.now(clock);
		// The end of a period is not part of it: the last day is the one before.
		Instant last = filter.to() == null || filter.to().isAfter(now) ? now : filter.to().minusNanos(1);
		long entries = audit.count(filter);

		List<Fact> facts = new ArrayList<>(List.of(new Fact("Period",
				(filter.from() == null ? "Until " : DATE.format(filter.from().atZone(zone)) + " – ") + DATE.format(last.atZone(zone)))));
		if (filter.projectId() != null) {
			ProjectRef project = projects.viewable(Set.of(filter.projectId()), actor).get(filter.projectId());
			facts.add(new Fact("Project", project == null ? "Project " + filter.projectId() : project.name()));
		}
		if (filter.userId() != null) {
			facts.add(new Fact("Person", name(audit.person(filter.userId()))));
		}
		if (filter.actions() != null && !filter.actions().isEmpty()) {
			facts.add(new Fact("Actions", filter.actions().stream().map(a -> Texts.label(a.name())).collect(Collectors.joining(", "))));
		}
		if (filter.subjectType() != null) {
			facts.add(new Fact("About", Texts.label(filter.subjectType().name())
					+ (filter.subjectId() == null ? "" : " " + filter.subjectId())));
		}
		facts.add(new Fact("Entries", entries));
		facts.add(new Fact("Created", DATE_TIME.format(now.atZone(zone)) + " (" + zone.getId() + ")"));

		return new ReportDocument("taskflow-audit" + (filter.from() == null ? "" : "_" + filter.from().atZone(zone).toLocalDate())
				+ "_" + last.atZone(zone).toLocalDate(), "Audit history", facts,
				List.of(new Table("Entries", COLUMNS, entries, out -> audit.forEach(filter, e -> out.row(
						LocalDateTime.ofInstant(e.occurredAt(), zone), who(e), Texts.label(e.action().name()),
						Texts.label(e.subjectType().name()), e.subjectName(), e.affectedUser() == null ? null : name(e.affectedUser()),
						value(e.action(), e.oldValue(), zone), value(e.action(), e.newValue(), zone), e.requestId())))));
	}

	private static String who(AuditEntry entry) {
		return entry.actor() != null ? name(entry.actor()) : entry.action() == AuditAction.SIGN_IN_FAILED ? "Unknown" : "System";
	}

	private static String name(Person person) {
		return person.name() == null ? "User " + person.id() : person.name();
	}

	/** Statuses, roles and points in time as a person reads them; everything else is text already. */
	private static String value(AuditAction action, String value, ZoneId zone) {
		if (value == null) {
			return null;
		}
		return switch (action) {
			case TASK_STATUS_CHANGED, TASK_PRIORITY_CHANGED, USER_CREATED, USER_ROLE_CHANGED, MEMBER_ADDED, MEMBER_ROLE_CHANGED,
					MEMBER_REMOVED -> Texts.label(value);
			case TASK_ESTIMATE_CHANGED -> value + " min";
			case TASK_DUE_DATE_CHANGED -> {
				try {
					yield DATE_TIME.format(Instant.parse(value).atZone(zone));
				} catch (DateTimeException e) {
					yield value;
				}
			}
			default -> value;
		};
	}
}
