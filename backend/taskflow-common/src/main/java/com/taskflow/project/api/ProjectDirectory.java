package com.taskflow.project.api;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.taskflow.common.security.CurrentUser;

/**
 * Project access checks and lookups for the other services, provided by the project service. Every rule is the one
 * the project service applies to its own endpoints. {@code actor} is the signed-in user, taken by the calling
 * service from the validated access token — never from request input.
 *
 * <p>If the project service cannot be asked, every method throws
 * {@link com.taskflow.common.error.Exceptions.ServiceUnavailableException}: access is never assumed.
 */
public interface ProjectDirectory {

	/**
	 * The project if the caller may view it; otherwise
	 * {@link com.taskflow.common.error.Exceptions.NotFoundException} (existence is not revealed).
	 */
	ProjectRef requireView(long projectId, CurrentUser actor);

	/** The project if the caller may manage it: 404 if not visible, 403 if not a manager, 409 if archived. */
	ProjectRef requireManage(long projectId, CurrentUser actor);

	/** IDs of the live (not archived) projects the caller may view: all of them for an administrator. */
	Set<Long> visibleLiveProjectIds(CurrentUser actor);

	/** The projects among {@code projectIds} that the caller may view, keyed by ID; others are absent. */
	Map<Long, ProjectRef> viewable(Collection<Long> projectIds, CurrentUser actor);

	/** Whether {@code userId} is a member of the project (in any project role). */
	boolean isMember(long projectId, long userId);

	/** The live projects the caller may view (all of them for an administrator), for dashboards and reports. */
	List<ProjectInfo> visibleLiveProjects(CurrentUser actor);

	/** The projects among {@code projectIds} that exist and are not archived (for system jobs; no access check). */
	Set<Long> liveProjectIds(Collection<Long> projectIds);

	/** Every membership of {@code projectIds}. Callers pass projects they have already checked access to. */
	List<ProjectMembership> memberships(Collection<Long> projectIds);

	/** User IDs of everyone who is a member of at least one of {@code projectIds}. */
	Set<Long> memberUserIds(Collection<Long> projectIds);
}
