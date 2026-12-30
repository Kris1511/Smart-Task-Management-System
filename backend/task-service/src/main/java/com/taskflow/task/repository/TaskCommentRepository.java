package com.taskflow.task.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.taskflow.task.entity.TaskComment;

public interface TaskCommentRepository extends JpaRepository<TaskComment, Long> {

	List<TaskComment> findByTaskIdOrderByCreatedAtAscIdAsc(long taskId);

	@Query("""
			select c.createdAt from TaskComment c
			where c.createdAt >= :from and c.createdAt < :to
			  and c.taskId in (select t.id from Task t where t.projectId in :projectIds)
			""")
	List<Instant> findTimes(@Param("projectIds") Collection<Long> projectIds, @Param("from") Instant from,
			@Param("to") Instant to);
}
