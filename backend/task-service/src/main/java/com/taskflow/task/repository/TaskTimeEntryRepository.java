package com.taskflow.task.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.taskflow.task.entity.TaskTimeEntry;

public interface TaskTimeEntryRepository extends JpaRepository<TaskTimeEntry, Long> {

	/** The person's running timer. */
	Optional<TaskTimeEntry> findByUserIdAndEndedAtIsNull(long userId);

	List<TaskTimeEntry> findByTaskIdOrderByStartedAtDescIdDesc(long taskId);

	List<TaskTimeEntry> findByTaskIdAndUserIdOrderByStartedAtDescIdDesc(long taskId, long userId);

	/** The person's entries that start in {@code from ≤ startedAt < to}, a running timer included. */
	@Query("""
			select e from TaskTimeEntry e
			where e.userId = :userId and e.startedAt >= :from and e.startedAt < :to
			order by e.startedAt desc, e.id desc
			""")
	List<TaskTimeEntry> findOfUser(@Param("userId") long userId, @Param("from") Instant from, @Param("to") Instant to);

	/** Entries of the person other than {@code exceptId} that share time with {@code from}–{@code to}; touching is allowed. */
	@Query("""
			select count(e) > 0 from TaskTimeEntry e
			where e.userId = :userId and e.id <> :exceptId
			  and e.startedAt < :to and (e.endedAt is null or e.endedAt > :from)
			""")
	boolean existsOverlap(@Param("userId") long userId, @Param("exceptId") long exceptId, @Param("from") Instant from,
			@Param("to") Instant to);

	/** Finished time on one task, by everybody; null if there is none. */
	@Query("select sum(e.durationSeconds) from TaskTimeEntry e where e.taskId = :taskId")
	Long sumSeconds(@Param("taskId") long taskId);

	// --- report ---------------------------------------------------------------------------

	/** Finished entries of live tasks that start in the period, added up per task and person. */
	@Query("""
			select t.projectId as projectId, t.id as taskId, e.userId as userId, sum(e.durationSeconds) as seconds
			from TaskTimeEntry e join Task t on t.id = e.taskId
			where t.deletedAt is null and t.projectId in :projectIds and e.endedAt is not null
			  and e.startedAt >= :from and e.startedAt < :to
			group by t.projectId, t.id, e.userId
			""")
	List<TimeTotal> sumByTaskAndUser(@Param("projectIds") Collection<Long> projectIds, @Param("from") Instant from,
			@Param("to") Instant to);

	/** Title, estimate and all finished time ever for each of {@code taskIds}. */
	@Query("""
			select t.id as taskId, t.title as title, t.estimatedMinutes as estimatedMinutes, sum(e.durationSeconds) as seconds
			from Task t left join TaskTimeEntry e on e.taskId = t.id
			where t.id in :taskIds
			group by t.id, t.title, t.estimatedMinutes
			""")
	List<TaskEffort> findEffort(@Param("taskIds") Collection<Long> taskIds);

	/** Estimate and all finished time of each live task completed in the period. */
	@Query("""
			select t.projectId as projectId, t.estimatedMinutes as estimatedMinutes, sum(e.durationSeconds) as seconds
			from Task t left join TaskTimeEntry e on e.taskId = t.id
			where t.deletedAt is null and t.projectId in :projectIds and t.completedAt >= :from and t.completedAt < :to
			group by t.id, t.projectId, t.estimatedMinutes
			""")
	List<CompletedTotal> findCompletedEffort(@Param("projectIds") Collection<Long> projectIds, @Param("from") Instant from,
			@Param("to") Instant to);

	interface CompletedTotal {
		long getProjectId();

		Integer getEstimatedMinutes();

		Long getSeconds();
	}

	interface TimeTotal {
		long getProjectId();

		long getTaskId();

		long getUserId();

		long getSeconds();
	}

	interface TaskEffort {
		long getTaskId();

		String getTitle();

		Integer getEstimatedMinutes();

		Long getSeconds();
	}
}
