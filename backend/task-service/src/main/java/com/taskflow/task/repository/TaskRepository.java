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

import com.taskflow.task.api.TaskCompletion;
import com.taskflow.task.entity.Task;
import com.taskflow.task.entity.TaskPriority;
import com.taskflow.task.entity.TaskStatus;

/** Only the task module may use this repository. Deleted tasks are excluded everywhere. */
public interface TaskRepository extends JpaRepository<Task, Long> {

	Optional<Task> findByIdAndDeletedAtIsNull(long id);

	/**
	 * Tasks in {@code projectIds} (never empty) matching the optional filters. {@code pattern}: lower-case
	 * LIKE pattern with {@code \} as escape, or null. {@code overdueAt}: when set, only tasks due before it
	 * that are not DONE. {@code open}: only tasks that are not DONE.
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
			  and (:open = false or t.status <> com.taskflow.task.entity.TaskStatus.DONE)
			  and (:overdueAt is null or (t.dueAt < :overdueAt
			        and t.status <> com.taskflow.task.entity.TaskStatus.DONE))
			""")
	Page<Task> search(@Param("projectIds") Collection<Long> projectIds, @Param("pattern") String pattern,
			@Param("status") TaskStatus status, @Param("priority") TaskPriority priority,
			@Param("assigneeId") Long assigneeId, @Param("unassigned") boolean unassigned,
			@Param("dueFrom") Instant dueFrom, @Param("dueTo") Instant dueTo, @Param("overdueAt") Instant overdueAt,
			@Param("open") boolean open,
			Pageable pageable);

	List<Task> findByIdInAndDeletedAtIsNull(Collection<Long> ids);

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

	// --- statistics (dashboard) ---------------------------------------------------------

	@Query("""
			select t.status as status, count(t) as tasks from Task t
			where t.deletedAt is null and t.projectId in :projectIds
			group by t.status
			""")
	List<StatusTotal> countByStatus(@Param("projectIds") Collection<Long> projectIds);

	@Query("""
			select t.priority as priority, count(t) as tasks from Task t
			where t.deletedAt is null and t.projectId in :projectIds
			  and t.status <> com.taskflow.task.entity.TaskStatus.DONE
			group by t.priority
			""")
	List<PriorityTotal> countOpenByPriority(@Param("projectIds") Collection<Long> projectIds);

	@Query("""
			select t.createdAt as createdAt, t.completedAt as completedAt from Task t
			where t.deletedAt is null and t.projectId in :projectIds and t.completedAt >= :since
			""")
	List<Completion> findCompletedSince(@Param("projectIds") Collection<Long> projectIds, @Param("since") Instant since);

	@Query("""
			select t.assigneeUserId as userId, count(t) as open,
			       sum(case when t.dueAt < :now then 1 else 0 end) as overdue,
			       sum(t.estimatedMinutes) as estimatedMinutes, count(t.estimatedMinutes) as withEstimate
			from Task t
			where t.deletedAt is null and t.projectId in :projectIds and t.assigneeUserId is not null
			  and t.status <> com.taskflow.task.entity.TaskStatus.DONE
			group by t.assigneeUserId
			""")
	List<AssigneeTotal> countOpenByAssignee(@Param("projectIds") Collection<Long> projectIds, @Param("now") Instant now);

	@Query("""
			select t.assigneeUserId as userId, count(t) as tasks from Task t
			where t.deletedAt is null and t.projectId in :projectIds and t.assigneeUserId is not null
			  and t.completedAt >= :since
			group by t.assigneeUserId
			""")
	List<AssigneeCount> countCompletedByAssignee(@Param("projectIds") Collection<Long> projectIds,
			@Param("since") Instant since);

	@Query("""
			select t from Task t
			where t.deletedAt is null and t.assigneeUserId is not null
			  and t.status <> com.taskflow.task.entity.TaskStatus.DONE
			  and t.dueAt >= :from and t.dueAt < :to
			order by t.dueAt, t.id
			""")
	List<Task> findOpenAssignedDueBetween(@Param("from") Instant from, @Param("to") Instant to);

	// --- analytics and reports ------------------------------------------------------------

	@Query("""
			select t.projectId as projectId, t.createdAt as at from Task t
			where t.deletedAt is null and t.projectId in :projectIds and t.createdAt >= :from and t.createdAt < :to
			""")
	List<ProjectInstant> findCreatedBetween(@Param("projectIds") Collection<Long> projectIds, @Param("from") Instant from,
			@Param("to") Instant to);

	@Query("""
			select t.projectId as projectId, t.completedAt as at from Task t
			where t.deletedAt is null and t.projectId in :projectIds and t.completedAt >= :from and t.completedAt < :to
			""")
	List<ProjectInstant> findCompletedBetween(@Param("projectIds") Collection<Long> projectIds,
			@Param("from") Instant from, @Param("to") Instant to);

	/**
	 * Tasks that were unfinished at some point in [from, to): created before {@code to}, not completed before {@code from}.
	 * Only those after the given project and task; 0 and 0 to start.
	 */
	@Query("""
			select t from Task t
			where t.deletedAt is null and t.projectId in :projectIds and t.createdAt < :to
			  and (t.completedAt is null or t.completedAt >= :from)
			  and (t.projectId > :afterProjectId or (t.projectId = :afterProjectId and t.id > :afterId))
			order by t.projectId, t.id
			""")
	List<Task> findOpenDuring(@Param("projectIds") Collection<Long> projectIds, @Param("from") Instant from,
			@Param("to") Instant to, @Param("afterProjectId") long afterProjectId, @Param("afterId") long afterId,
			Pageable limit);

	@Query("""
			select count(t) from Task t
			where t.deletedAt is null and t.projectId in :projectIds and t.createdAt < :to
			  and (t.completedAt is null or t.completedAt >= :from)
			""")
	long countOpenDuring(@Param("projectIds") Collection<Long> projectIds, @Param("from") Instant from,
			@Param("to") Instant to);

	/** Unfinished tasks due before {@code to}, and after {@code from} or, with a higher ID, exactly then. */
	@Query("""
			select t from Task t
			where t.deletedAt is null and t.projectId in :projectIds
			  and t.status <> com.taskflow.task.entity.TaskStatus.DONE
			  and (:assigneeId is null or t.assigneeUserId = :assigneeId)
			  and t.dueAt < :to and (t.dueAt > :from or (t.dueAt = :from and t.id > :afterId))
			order by t.dueAt, t.id
			""")
	List<Task> findDue(@Param("projectIds") Collection<Long> projectIds, @Param("assigneeId") Long assigneeId,
			@Param("from") Instant from, @Param("afterId") long afterId, @Param("to") Instant to, Pageable limit);

	@Query("""
			select count(t) from Task t
			where t.deletedAt is null and t.projectId in :projectIds
			  and t.status <> com.taskflow.task.entity.TaskStatus.DONE
			  and (:assigneeId is null or t.assigneeUserId = :assigneeId)
			  and t.dueAt >= :from and t.dueAt < :to
			""")
	long countDue(@Param("projectIds") Collection<Long> projectIds, @Param("assigneeId") Long assigneeId,
			@Param("from") Instant from, @Param("to") Instant to);

	@Query("""
			select t.assigneeUserId as userId, count(t) as tasks from Task t
			where t.deletedAt is null and t.projectId in :projectIds and t.assigneeUserId is not null
			  and t.status <> com.taskflow.task.entity.TaskStatus.DONE
			  and t.dueAt >= :from and t.dueAt < :to
			group by t.assigneeUserId
			""")
	List<AssigneeCount> countDueByAssignee(@Param("projectIds") Collection<Long> projectIds, @Param("from") Instant from,
			@Param("to") Instant to);

	@Query("""
			select new com.taskflow.task.api.TaskCompletion(t.projectId, t.assigneeUserId, t.createdAt, t.dueAt, t.completedAt)
			from Task t
			where t.deletedAt is null and t.projectId in :projectIds and t.completedAt >= :from and t.completedAt < :to
			""")
	List<TaskCompletion> findCompletions(@Param("projectIds") Collection<Long> projectIds, @Param("from") Instant from,
			@Param("to") Instant to);

	interface ProjectInstant {
		long getProjectId();

		Instant getAt();
	}

	interface StatusTotal {
		TaskStatus getStatus();

		long getTasks();
	}

	interface PriorityTotal {
		TaskPriority getPriority();

		long getTasks();
	}

	interface Completion {
		Instant getCreatedAt();

		Instant getCompletedAt();
	}

	interface AssigneeTotal {
		long getUserId();

		long getOpen();

		Long getOverdue();

		Long getEstimatedMinutes();

		long getWithEstimate();
	}

	interface AssigneeCount {
		long getUserId();

		long getTasks();
	}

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
