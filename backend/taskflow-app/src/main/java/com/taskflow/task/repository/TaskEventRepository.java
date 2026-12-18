package com.taskflow.task.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.taskflow.task.entity.TaskEvent;

public interface TaskEventRepository extends JpaRepository<TaskEvent, Long> {

	List<TaskEvent> findByTaskIdOrderByCreatedAtAscIdAsc(long taskId);
}
