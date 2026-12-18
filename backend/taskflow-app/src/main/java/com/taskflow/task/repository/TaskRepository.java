package com.taskflow.task.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.taskflow.task.entity.Task;
import com.taskflow.task.entity.TaskPriority;
import com.taskflow.task.entity.TaskStatus;

/** Only the task module may use this repository. Deleted tasks are excluded everywhere. */
public interface TaskRepository extends JpaRepository<Task, Long> {

	Optional<Task> findByIdAndDeletedAtIsNull(long id);

	/**
	 * Tasks in {@code projectIds} (never empty) matching the optional filters. {@code pattern}: lower-case
	 * LIKE pattern with {@code \} as escape, or null. {@code overdueAt}: when set, only tasks due before it
	 * that are not DONE.
	 */
	@Query("""
			select t from Task t
			where t.deletedAt is null
			  and t.projectId in :projectIds
			  and (:pattern is null or lower(t.title) like :pattern escape '\\')
			  and (:status is null or t.status = :status)
			  and (:priority is null or t.priority = :priority)
			  and (:assigneeId is null or t.assigneeUserId = :assigneeId)
			  and (:unassigned = false or t.assigneeUserId is null)
			  and (:dueFrom is null or t.dueAt >= :dueFrom)
			  and (:dueTo is null or t.dueAt < :dueTo)
			  and (:overdueAt is null or (t.dueAt < :overdueAt
			        and t.status <> com.taskflow.task.entity.TaskStatus.DONE))
			""")
	Page<Task> search(@Param("projectIds") Collection<Long> projectIds, @Param("pattern") String pattern,
			@Param("status") TaskStatus status, @Param("priority") TaskPriority priority,
			@Param("assigneeId") Long assigneeId, @Param("unassigned") boolean unassigned,
			@Param("dueFrom") Instant dueFrom, @Param("dueTo") Instant dueTo, @Param("overdueAt") Instant overdueAt,
			Pageable pageable);

	/** Unfinished tasks of one assignee in one project (for unassigning a removed member). */
	@Query("""
			select t from Task t
			where t.deletedAt is null and t.projectId = :projectId and t.assigneeUserId = :userId
			  and t.status <> com.taskflow.task.entity.TaskStatus.DONE
			""")
	List<Task> findOpenByProjectAndAssignee(@Param("projectId") long projectId, @Param("userId") long userId);

	@Query("""
			select t.projectId as projectId, t.status as status, count(t) as tasks from Task t
			where t.deletedAt is null and t.projectId in :projectIds
			group by t.projectId, t.status
			""")
	List<StatusCount> countByProjectAndStatus(@Param("projectIds") Collection<Long> projectIds);

	@Query("""
			select t.projectId as projectId, count(t) as tasks from Task t
			where t.deletedAt is null and t.projectId in :projectIds and t.dueAt < :now
			  and t.status <> com.taskflow.task.entity.TaskStatus.DONE
			group by t.projectId
			""")
	List<OverdueCount> countOverdueByProject(@Param("projectIds") Collection<Long> projectIds, @Param("now") Instant now);

	interface StatusCount {
		long getProjectId();

		TaskStatus getStatus();

		long getTasks();
	}

	interface OverdueCount {
		long getProjectId();

		long getTasks();
	}
}
