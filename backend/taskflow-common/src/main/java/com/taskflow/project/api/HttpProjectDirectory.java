package com.taskflow.project.api;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.RestClient;

import com.taskflow.common.error.Exceptions.NotFoundException;
import com.taskflow.common.internal.IdBatches;
import com.taskflow.common.internal.RemoteApiException;
import com.taskflow.common.internal.ServiceClient;
import com.taskflow.common.security.CurrentUser;

/**
 * {@link ProjectDirectory} over HTTP: asks the project service's {@value #BASE_PATH} endpoints. All of them only
 * read (the POSTs carry ID lists), so every call is safe to repeat.
 */
public class HttpProjectDirectory implements ProjectDirectory {

	public static final String BASE_PATH = "/internal/projects";
	private static final String ACTOR = "userId={userId}&role={role}";

	private static final ParameterizedTypeReference<Set<Long>> IDS = new ParameterizedTypeReference<>() {
	};
	private static final ParameterizedTypeReference<List<ProjectRef>> REFS = new ParameterizedTypeReference<>() {
	};
	private static final ParameterizedTypeReference<List<ProjectInfo>> INFOS = new ParameterizedTypeReference<>() {
	};
	private static final ParameterizedTypeReference<List<ProjectMembership>> MEMBERSHIPS = new ParameterizedTypeReference<>() {
	};

	private final ServiceClient projects;

	public HttpProjectDirectory(ServiceClient projects) {
		this.projects = projects;
	}

	@Override
	public ProjectRef requireView(long projectId, CurrentUser actor) {
		return access(projectId, actor, false);
	}

	@Override
	public ProjectRef requireManage(long projectId, CurrentUser actor) {
		return access(projectId, actor, true);
	}

	private ProjectRef access(long projectId, CurrentUser actor, boolean manage) {
		try {
			return read(rest -> rest.get()
					.uri(BASE_PATH + "/{id}/access?manage={manage}&" + ACTOR, projectId, manage, actor.id(), actor.role())
					.retrieve().body(ProjectRef.class));
		}
		catch (RemoteApiException e) {
			if (e.getStatus() == HttpStatus.NOT_FOUND) {
				// The contract's own exception: callers replace it, e.g. to say "task not found" instead.
				throw new NotFoundException(e.getMessage());
			}
			throw e;
		}
	}

	@Override
	public Set<Long> visibleLiveProjectIds(CurrentUser actor) {
		return read(rest -> rest.get().uri(BASE_PATH + "/visible-ids?" + ACTOR, actor.id(), actor.role())
				.retrieve().body(IDS));
	}

	@Override
	public List<ProjectInfo> visibleLiveProjects(CurrentUser actor) {
		return read(rest -> rest.get().uri(BASE_PATH + "/visible?" + ACTOR, actor.id(), actor.role())
				.retrieve().body(INFOS));
	}

	@Override
	public Map<Long, ProjectRef> viewable(Collection<Long> projectIds, CurrentUser actor) {
		Map<Long, ProjectRef> found = new HashMap<>();
		for (List<Long> batch : IdBatches.of(projectIds)) {
			List<ProjectRef> refs = read(rest -> rest.post()
					.uri(BASE_PATH + "/viewable?" + ACTOR, actor.id(), actor.role())
					.body(new ProjectIdsRequest(batch)).retrieve().body(REFS));
			found.putAll(refs.stream().collect(Collectors.toMap(ProjectRef::id, Function.identity())));
		}
		return found;
	}

	@Override
	public boolean isMember(long projectId, long userId) {
		return read(rest -> rest.get().uri(BASE_PATH + "/{id}/members/{userId}", projectId, userId)
				.retrieve().body(Boolean.class));
	}

	@Override
	public Set<Long> liveProjectIds(Collection<Long> projectIds) {
		Set<Long> live = new HashSet<>();
		for (List<Long> batch : IdBatches.of(projectIds)) {
			live.addAll(read(rest -> rest.post().uri(BASE_PATH + "/live-ids").body(new ProjectIdsRequest(batch))
					.retrieve().body(IDS)));
		}
		return live;
	}

	@Override
	public List<ProjectMembership> memberships(Collection<Long> projectIds) {
		List<ProjectMembership> found = new ArrayList<>();
		for (List<Long> batch : IdBatches.of(projectIds)) {
			found.addAll(read(rest -> rest.post().uri(BASE_PATH + "/memberships").body(new ProjectIdsRequest(batch))
					.retrieve().body(MEMBERSHIPS)));
		}
		return found;
	}

	@Override
	public Set<Long> memberUserIds(Collection<Long> projectIds) {
		return memberships(projectIds).stream().map(ProjectMembership::userId).collect(Collectors.toSet());
	}

	private <T> T read(Function<RestClient, T> request) {
		T body = projects.read(request);
		if (body == null) {
			throw new IllegalStateException("The project service answered without a body");
		}
		return body;
	}
}
