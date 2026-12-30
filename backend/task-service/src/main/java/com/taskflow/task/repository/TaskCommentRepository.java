package com.taskflow.task.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.taskflow.task.entity.TaskComment;

import jakarta.persistence.LockModeType;

public interface TaskCommentRepository extends JpaRepository<TaskComment, Long> {

	@EntityGraph(attributePaths = "mentions")
	List<TaskComment> findByTaskIdAndDeletedAtIsNullOrderByCreatedAtAscIdAsc(long taskId);

	boolean existsByIdAndTaskIdAndDeletedAtIsNull(long id, long taskId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select c from TaskComment c where c.id = :id and c.taskId = :taskId and c.deletedAt is null")
	Optional<TaskComment> findForChange(@Param("id") long id, @Param("taskId") long taskId);

	@Query("""
			select c.createdAt from TaskComment c
			where c.createdAt >= :from and c.createdAt < :to
			  and c.taskId in (select t.id from Task t where t.projectId in :projectIds)
			""")
	List<Instant> findTimes(@Param("projectIds") Collection<Long> projectIds, @Param("from") Instant from,
			@Param("to") Instant to);
}
