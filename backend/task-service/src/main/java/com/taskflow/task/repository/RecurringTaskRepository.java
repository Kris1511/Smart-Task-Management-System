package com.taskflow.task.repository;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

import com.taskflow.task.entity.RecurringTask;

import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;

public interface RecurringTaskRepository extends JpaRepository<RecurringTask, Long> {

	@Query("""
			select r from RecurringTask r
			where r.projectId in :projectIds
			  and (:includeEnded = true or r.status <> com.taskflow.task.entity.RecurringTaskStatus.ENDED)
			""")
	Page<RecurringTask> search(@Param("projectIds") Collection<Long> projectIds, @Param("includeEnded") boolean includeEnded,
			Pageable pageable);

	/** Rules whose next task is to be created now; {@code id}: only this one, or null. Only active rules have a next run. */
	@Query("""
			select r.id as id, r.projectId as projectId, r.assigneeUserId as assigneeUserId from RecurringTask r
			where r.nextRunAt <= :now and (:id is null or r.id = :id)
			order by r.nextRunAt, r.id
			""")
	List<DueRule> findDue(@Param("now") Instant now, @Param("id") Long id);

	/** Locks the rule for this transaction; empty if another one is working on it at this moment (SKIP LOCKED). */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
	@Query("select r from RecurringTask r where r.id = :id")
	Optional<RecurringTask> findUnlockedForUpdate(@Param("id") long id);

	/** The newest date a task was created for, deleted tasks included: a deleted one is not created again. */
	@Query("select max(t.occurrenceDate) from Task t where t.recurringTaskId = :id")
	LocalDate findLastOccurrence(@Param("id") long id);

	interface DueRule {
		long getId();

		long getProjectId();

		Long getAssigneeUserId();
	}
}
