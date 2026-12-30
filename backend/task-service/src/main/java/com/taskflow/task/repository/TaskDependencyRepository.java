package com.taskflow.task.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.taskflow.task.entity.Task;
import com.taskflow.task.entity.TaskDependency;

/** Dependencies on or of deleted tasks are left out everywhere: they no longer count. */
public interface TaskDependencyRepository extends JpaRepository<TaskDependency, Long> {

	Optional<TaskDependency> findByPredecessorTaskIdAndSuccessorTaskId(long predecessorTaskId, long successorTaskId);

	/** The tasks {@code taskId} waits for. */
	@Query("""
			select p from TaskDependency d join Task p on p.id = d.predecessorTaskId
			where d.successorTaskId = :taskId and p.deletedAt is null
			order by p.statusRank, p.id
			""")
	List<Task> findPredecessors(@Param("taskId") long taskId);

	/** The tasks that wait for {@code taskId}. */
	@Query("""
			select s from TaskDependency d join Task s on s.id = d.successorTaskId
			where d.predecessorTaskId = :taskId and s.deletedAt is null
			order by s.statusRank, s.id
			""")
	List<Task> findSuccessors(@Param("taskId") long taskId);

	/** Titles of the unfinished tasks {@code taskId} waits for. */
	@Query("""
			select p.title from TaskDependency d join Task p on p.id = d.predecessorTaskId
			where d.successorTaskId = :taskId and p.deletedAt is null
			  and p.status <> com.taskflow.task.entity.TaskStatus.DONE
			order by p.id
			""")
	List<String> findOpenPredecessorTitles(@Param("taskId") long taskId);

	/** How many unfinished tasks each of {@code taskIds} waits for; tasks that wait for none are absent. */
	@Query("""
			select d.successorTaskId as taskId, count(p) as tasks
			from TaskDependency d join Task p on p.id = d.predecessorTaskId
			where d.successorTaskId in :taskIds and p.deletedAt is null
			  and p.status <> com.taskflow.task.entity.TaskStatus.DONE
			group by d.successorTaskId
			""")
	List<OpenPredecessors> countOpenPredecessors(@Param("taskIds") Collection<Long> taskIds);

	/** Every dependency between the live tasks of a project. */
	@Query("""
			select d.predecessorTaskId as predecessorTaskId, d.successorTaskId as successorTaskId
			from TaskDependency d
			join Task p on p.id = d.predecessorTaskId
			join Task s on s.id = d.successorTaskId
			where s.projectId = :projectId and p.deletedAt is null and s.deletedAt is null
			""")
	List<Link> findLinks(@Param("projectId") long projectId);

	interface OpenPredecessors {
		long getTaskId();

		long getTasks();
	}

	interface Link {
		long getPredecessorTaskId();

		long getSuccessorTaskId();
	}
}
