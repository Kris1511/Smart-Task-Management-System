package com.taskflow.project.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.taskflow.project.entity.ProjectMember;

/** Only the project module may use this repository. */
public interface ProjectMemberRepository extends JpaRepository<ProjectMember, Long> {

	Optional<ProjectMember> findByProjectIdAndUserId(long projectId, long userId);

	boolean existsByProjectIdAndUserId(long projectId, long userId);

	List<ProjectMember> findByProjectId(long projectId);

	List<ProjectMember> findByUserIdAndProjectIdIn(long userId, Collection<Long> projectIds);

	List<ProjectMember> findByProjectIdIn(Collection<Long> projectIds);

	@Query("select m.projectId as projectId, count(m) as members from ProjectMember m where m.projectId in :ids group by m.projectId")
	List<MemberCount> countByProjectIds(@Param("ids") Collection<Long> projectIds);

	@Query("select distinct m.userId from ProjectMember m where m.projectId in :ids")
	List<Long> findUserIdsByProjectIds(@Param("ids") Collection<Long> projectIds);

	interface MemberCount {
		long getProjectId();

		long getMembers();
	}
}
