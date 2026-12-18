package com.taskflow.task.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.taskflow.task.entity.TaskComment;

public interface TaskCommentRepository extends JpaRepository<TaskComment, Long> {

	List<TaskComment> findByTaskIdOrderByCreatedAtAscIdAsc(long taskId);
}
