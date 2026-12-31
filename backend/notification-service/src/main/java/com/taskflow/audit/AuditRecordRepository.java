package com.taskflow.audit;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import com.taskflow.common.audit.AuditAction;
import com.taskflow.common.audit.AuditSubject;

/** Deliberately without any way to change or delete an entry. */
interface AuditRecordRepository extends Repository<AuditRecord, Long> {

	/** A filter that is null does not apply. */
	@Query("""
			select a from AuditRecord a
			where (:from is null or a.occurredAt >= :from)
			  and (:to is null or a.occurredAt < :to)
			  and (:userId is null or a.actorUserId = :userId)
			  and a.action in :actions
			  and (:subjectType is null or a.subjectType = :subjectType)
			  and (:subjectId is null or a.subjectId = :subjectId)
			  and (:projectId is null or a.projectId = :projectId)
			""")
	Page<AuditRecord> search(@Param("from") Instant from, @Param("to") Instant to, @Param("userId") Long userId,
			@Param("actions") Collection<AuditAction> actions, @Param("subjectType") AuditSubject subjectType,
			@Param("subjectId") Long subjectId, @Param("projectId") Long projectId, Pageable pageable);

	/**
	 * The same entries, newest first, from just before the given one on: entries that are added meanwhile cannot move what
	 * comes next, as they would with page numbers.
	 */
	@Query("""
			select a from AuditRecord a
			where (:from is null or a.occurredAt >= :from)
			  and (a.occurredAt < :before or (a.occurredAt = :before and a.id < :beforeId))
			  and (:userId is null or a.actorUserId = :userId)
			  and a.action in :actions
			  and (:subjectType is null or a.subjectType = :subjectType)
			  and (:subjectId is null or a.subjectId = :subjectId)
			  and (:projectId is null or a.projectId = :projectId)
			order by a.occurredAt desc, a.id desc
			""")
	List<AuditRecord> findBefore(@Param("from") Instant from, @Param("before") Instant before, @Param("beforeId") long beforeId,
			@Param("userId") Long userId, @Param("actions") Collection<AuditAction> actions,
			@Param("subjectType") AuditSubject subjectType, @Param("subjectId") Long subjectId,
			@Param("projectId") Long projectId, Limit limit);
}
