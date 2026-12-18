package com.taskflow.project.api;

import java.util.Collection;
import java.util.Map;
import java.util.Set;

import com.taskflow.common.security.CurrentUser;

/**
 * The project module's public contract (access checks and lookups). Other modules use this instead of
 * the project tables, so in Phase 8 it can be replaced by a client of the project service. Every rule
 * is the one {@code ProjectAccess} applies to the project endpoints themselves.
 */
public interface ProjectDirectory {

	/** The project if the caller may view it; otherwise 404 (existence is not revealed). */
	ProjectRef requireView(long projectId, CurrentUser actor);

	/** The project if the caller may manage it: 404 if not visible, 403 if not a manager, 409 if archived. */
	ProjectRef requireManage(long projectId, CurrentUser actor);

	/** IDs of the live (not archived) projects the caller may view: all of them for an administrator. */
	Set<Long> visibleLiveProjectIds(CurrentUser actor);

	/** The projects among {@code projectIds} that the caller may view, keyed by ID; others are absent. */
	Map<Long, ProjectRef> viewable(Collection<Long> projectIds, CurrentUser actor);

	/** Whether {@code userId} is a member of the project (in any project role). */
	boolean isMember(long projectId, long userId);
}
