package com.taskflow.task.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.taskflow.task.entity.TaskCommentVersion;

public interface TaskCommentVersionRepository extends JpaRepository<TaskCommentVersion, Long> {

	List<TaskCommentVersion> findByCommentIdOrderByIdDesc(long commentId);
}
