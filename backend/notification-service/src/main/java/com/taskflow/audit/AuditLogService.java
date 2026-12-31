package com.taskflow.audit;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.taskflow.audit.AuditDtos.AuditEntry;
import com.taskflow.audit.AuditDtos.Person;
import com.taskflow.auth.api.UserDirectory;
import com.taskflow.auth.api.UserSummary;
import com.taskflow.common.audit.AuditAction;
import com.taskflow.common.audit.AuditEvent;
import com.taskflow.common.audit.AuditSubject;
import com.taskflow.common.error.Exceptions.ServiceUnavailableException;
import com.taskflow.common.web.CorrelationIdFilter;
import com.taskflow.common.web.PageQuery;
import com.taskflow.common.web.PageResponse;

/** The audit log of all services: who did what, and when. Entries are added and read, never changed or deleted. */
@Service
public class AuditLogService {

	private static final Logger log = LoggerFactory.getLogger(AuditLogService.class);

	private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("occurredAt"), Sort.Order.desc("id"));

	private static final int BATCH = 500;
	private static final Instant END_OF_TIME = Instant.parse("9999-01-01T00:00:00Z");

	private final AuditRecordRepository records;
	private final JdbcTemplate jdbc;
	private final UserDirectory users;

	/** Null, or empty for the actions, means any. {@code userId}: who did it. */
	public record AuditFilter(Instant from, Instant to, Long userId, Collection<AuditAction> actions, AuditSubject subjectType,
			Long subjectId, Long projectId) {

		private Collection<AuditAction> anyOf() {
			return actions == null || actions.isEmpty() ? EnumSet.allOf(AuditAction.class) : actions;
		}
	}

	AuditLogService(AuditRecordRepository records, JdbcTemplate jdbc, UserDirectory users) {
		this.records = records;
		this.jdbc = jdbc;
		this.users = users;
	}

	/** Adds an entry. An event that arrives a second time changes nothing. */
	public void add(UUID eventId, AuditEvent event) {
		jdbc.update("""
				INSERT INTO audit_logs (event_id, action, occurred_at, actor_user_id, subject_type, subject_id, subject_name,
				                        project_id, affected_user_id, old_value, new_value, request_id)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
				ON DUPLICATE KEY UPDATE id = id""", eventId.toString(), event.action().name(),
				LocalDateTime.ofInstant(event.occurredAt(), ZoneOffset.UTC), event.actorUserId(), event.subjectType().name(),
				event.subjectId(), event.subjectName(), event.projectId(), event.affectedUserId(), event.oldValue(),
				event.newValue(), MDC.get(CorrelationIdFilter.MDC_KEY));
	}

	/** Newest first. Not one transaction: no database connection is held while the auth service is asked for the names. */
	public PageResponse<AuditEntry> search(AuditFilter filter, int page, int size) {
		Page<AuditRecord> found = find(filter, PageQuery.of(page, size, null, Map.of(), NEWEST_FIRST));
		Map<Long, UserSummary> people = people(found.getContent());
		return PageResponse.from(found, record -> entry(record, people));
	}

	private Page<AuditRecord> find(AuditFilter filter, PageRequest request) {
		return records.search(filter.from(), filter.to(), filter.userId(), filter.anyOf(), filter.subjectType(), filter.subjectId(),
				filter.projectId(), request);
	}

	long count(AuditFilter filter) {
		return find(filter, PageRequest.of(0, 1)).getTotalElements();
	}

	/** All entries, newest first, read in batches. */
	void forEach(AuditFilter filter, Consumer<AuditEntry> action) {
		Instant before = filter.to() == null ? END_OF_TIME : filter.to();
		long beforeId = 0;
		List<AuditRecord> batch;
		do {
			batch = records.findBefore(filter.from(), before, beforeId, filter.userId(), filter.anyOf(), filter.subjectType(),
					filter.subjectId(), filter.projectId(), Limit.of(BATCH));
			Map<Long, UserSummary> people = people(batch);
			batch.forEach(record -> action.accept(entry(record, people)));
			if (!batch.isEmpty()) {
				before = batch.get(batch.size() - 1).getOccurredAt();
				beforeId = batch.get(batch.size() - 1).getId();
			}
		} while (batch.size() == BATCH);
	}

	Person person(long userId) {
		return person(userId, lookUp(Set.of(userId)));
	}

	private Map<Long, UserSummary> people(Collection<AuditRecord> found) {
		Set<Long> ids = new HashSet<>();
		for (AuditRecord record : found) {
			ids.add(record.getActorUserId());
			ids.add(record.getAffectedUserId());
			if (record.getAction().valuesAreUsers()) {
				ids.add(id(record.getOldValue()));
				ids.add(id(record.getNewValue()));
			}
		}
		ids.remove(null);
		return ids.isEmpty() ? Map.of() : lookUp(ids);
	}

	private Map<Long, UserSummary> lookUp(Set<Long> ids) {
		try {
			return users.findByIds(ids);
		} catch (ServiceUnavailableException e) {
			log.warn("The audit log is shown without names: the auth service is unavailable");
			return Map.of();
		}
	}

	private static AuditEntry entry(AuditRecord r, Map<Long, UserSummary> people) {
		boolean users = r.getAction().valuesAreUsers();
		return new AuditEntry(r.getId(), r.getOccurredAt(), r.getAction(), person(r.getActorUserId(), people), r.getSubjectType(),
				r.getSubjectId(), r.getSubjectName(), r.getProjectId(), person(r.getAffectedUserId(), people),
				users ? name(r.getOldValue(), people) : r.getOldValue(), users ? name(r.getNewValue(), people) : r.getNewValue(),
				r.getRequestId());
	}

	private static Person person(Long id, Map<Long, UserSummary> people) {
		if (id == null) {
			return null;
		}
		UserSummary user = people.get(id);
		return new Person(id, user == null ? null : user.fullName());
	}

	private static String name(String userId, Map<Long, UserSummary> people) {
		Person person = person(id(userId), people);
		return person == null ? userId : person.name() == null ? "User " + userId : person.name();
	}

	private static Long id(String text) {
		try {
			return text == null ? null : Long.valueOf(text);
		} catch (NumberFormatException e) {
			return null;
		}
	}
}
