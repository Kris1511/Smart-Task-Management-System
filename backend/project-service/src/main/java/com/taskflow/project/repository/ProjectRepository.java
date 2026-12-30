package com.taskflow.project.repository;

import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.taskflow.project.entity.Project;
import com.taskflow.project.entity.ProjectStatus;

/** Only the project module may use this repository. */
public interface ProjectRepository extends JpaRepository<Project, Long> {

	/**
	 * Projects visible to {@code memberUserId} (null = all projects, for administrators).
	 * {@code pattern}: lower-case LIKE pattern with {@code \} as escape, or null.
	 */
	@Query("""
			select p from Project p
			where ((:archived = true and p.deletedAt is not null) or (:archived = false and p.deletedAt is null))
			  and (:pattern is null or lower(p.name) like :pattern escape '\\')
			  and (:status is null or p.status = :status)
			  and (:memberUserId is null or exists (
			        select 1 from ProjectMember m where m.projectId = p.id and m.userId = :memberUserId))
			""")
	Page<Project> search(@Param("pattern") String pattern, @Param("status") ProjectStatus status,
			@Param("archived") boolean archived, @Param("memberUserId") Long memberUserId, Pageable pageable);

	@Query("select p.id from Project p where p.deletedAt is null")
	List<Long> findLiveIds();

	@Query("""
			select p.id from Project p
			where p.deletedAt is null
			  and exists (select 1 from ProjectMember m where m.projectId = p.id and m.userId = :userId)
			""")
	List<Long> findLiveIdsForMember(@Param("userId") long userId);

	List<Project> findByDeletedAtIsNull();

	@Query("""
			select p from Project p
			where p.deletedAt is null
			  and exists (select 1 from ProjectMember m where m.projectId = p.id and m.userId = :userId)
			""")
	List<Project> findLiveForMember(@Param("userId") long userId);
}
