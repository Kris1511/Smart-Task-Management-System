package com.taskflow.task.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.taskflow.task.entity.TaskEvent;

public interface TaskEventRepository extends JpaRepository<TaskEvent, Long> {

	List<TaskEvent> findByTaskIdOrderByCreatedAtAscIdAsc(long taskId);

	@Query("""
			select e.createdAt from TaskEvent e
			where e.createdAt >= :from and e.createdAt < :to
			  and e.taskId in (select t.id from Task t where t.projectId in :projectIds)
			""")
	List<Instant> findTimes(@Param("projectIds") Collection<Long> projectIds, @Param("from") Instant from,
			@Param("to") Instant to);
}
