package com.taskflow.testsupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.LongStream;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import com.taskflow.common.error.ApiException;
import com.taskflow.common.error.Exceptions.NotFoundException;
import com.taskflow.common.internal.IdBatches;
import com.taskflow.common.security.CurrentUser;
import com.taskflow.common.security.Role;
import com.taskflow.project.api.ProjectDirectory;
import com.taskflow.project.api.ProjectInfo;
import com.taskflow.project.api.ProjectMembership;
import com.taskflow.project.api.ProjectRef;

/**
 * What every {@link ProjectDirectory} must do. Run against the real one (HTTP client, endpoint and database, in the
 * project service) and against the fake the task service's tests use, so that access tests built on the fake mean
 * something.
 */
public interface ProjectDirectoryContract {

	long UNKNOWN = 999_999_999L;

	ProjectDirectory directory();

	/** An active user with this account role. */
	CurrentUser person(Role role);

	/** A live project owned by {@code owner}. */
	long project(CurrentUser owner, String name, String status, LocalDate start, LocalDate end);

	/** Makes {@code user} a member with this project role, even where the API would refuse the combination. */
	void member(long projectId, CurrentUser user, String projectRole);

	void archive(long projectId);

	private long project(CurrentUser owner, String name) {
		return project(owner, name, "ACTIVE", null, null);
	}

	private static void refused(HttpStatus status, ThrowingCallable call) {
		assertThatThrownBy(call).isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus()).isEqualTo(status));
	}

	@Test
	default void viewingNeedsMembershipAndManagingNeedsBothRoles() {
		CurrentUser owner = person(Role.PROJECT_MANAGER);
		CurrentUser coManager = person(Role.PROJECT_MANAGER);
		CurrentUser plainPm = person(Role.PROJECT_MANAGER);
		CurrentUser employee = person(Role.EMPLOYEE);
		CurrentUser demoted = person(Role.EMPLOYEE);
		CurrentUser admin = person(Role.ADMIN);
		CurrentUser stranger = person(Role.PROJECT_MANAGER);
		long id = project(owner, "Access “rules” ü");
		member(id, coManager, "MANAGER");
		member(id, plainPm, "MEMBER");
		member(id, employee, "MEMBER");
		member(id, demoted, "MANAGER"); // still a manager of the project, but no longer has a manager's account

		for (CurrentUser manager : List.of(owner, coManager, admin)) {
			ProjectRef expected = new ProjectRef(id, "Access “rules” ü", false, true);
			assertThat(directory().requireView(id, manager)).isEqualTo(expected);
			assertThat(directory().requireManage(id, manager)).isEqualTo(expected);
		}
		for (CurrentUser viewer : List.of(plainPm, employee, demoted)) {
			assertThat(directory().requireView(id, viewer).canManage()).isFalse();
			refused(HttpStatus.FORBIDDEN, () -> directory().requireManage(id, viewer));
		}
		// Not a member: the project does not exist, as far as they can tell. Callers rely on this exact exception.
		assertThatThrownBy(() -> directory().requireView(id, stranger)).isInstanceOf(NotFoundException.class);
		assertThatThrownBy(() -> directory().requireManage(id, stranger)).isInstanceOf(NotFoundException.class);
		assertThatThrownBy(() -> directory().requireView(UNKNOWN, admin)).isInstanceOf(NotFoundException.class);
	}

	@Test
	default void archivedProjectsAreReadOnlyAndNotLive() {
		CurrentUser owner = person(Role.PROJECT_MANAGER);
		CurrentUser employee = person(Role.EMPLOYEE);
		CurrentUser admin = person(Role.ADMIN);
		long live = project(owner, "Live");
		long archived = project(owner, "Archived");
		member(live, employee, "MEMBER");
		member(archived, employee, "MEMBER");
		archive(archived);

		assertThat(directory().requireView(archived, employee).archived()).isTrue();
		refused(HttpStatus.CONFLICT, () -> directory().requireManage(archived, owner));
		refused(HttpStatus.FORBIDDEN, () -> directory().requireManage(archived, employee));
		assertThat(directory().visibleLiveProjectIds(employee)).containsExactly(live);
		assertThat(directory().visibleLiveProjects(employee)).extracting(ProjectInfo::id).containsExactly(live);
		assertThat(directory().visibleLiveProjectIds(admin)).contains(live).doesNotContain(archived);
		assertThat(directory().viewable(List.of(live, archived), employee)).containsOnlyKeys(live, archived);
		assertThat(directory().liveProjectIds(List.of(live, archived, UNKNOWN))).containsExactly(live);
	}

	@Test
	default void listsContainOnlyWhatTheCallerMaySee() {
		CurrentUser owner = person(Role.PROJECT_MANAGER);
		CurrentUser employee = person(Role.EMPLOYEE);
		CurrentUser admin = person(Role.ADMIN);
		LocalDate start = LocalDate.of(2027, 1, 4);
		LocalDate end = LocalDate.of(2027, 3, 31);
		long shared = project(owner, "Shared", "ON_HOLD", start, end);
		long hidden = project(owner, "Hidden");
		member(shared, employee, "MEMBER");

		assertThat(directory().visibleLiveProjectIds(employee)).containsExactly(shared);
		assertThat(directory().visibleLiveProjects(employee))
				.containsExactly(new ProjectInfo(shared, "Shared", "ON_HOLD", start, end));
		assertThat(directory().visibleLiveProjects(owner)).extracting(ProjectInfo::id).containsExactlyInAnyOrder(shared, hidden);
		assertThat(directory().visibleLiveProjects(admin)).extracting(ProjectInfo::id).contains(shared, hidden);
		assertThat(directory().visibleLiveProjectIds(person(Role.EMPLOYEE))).isEmpty();

		assertThat(directory().viewable(List.of(shared, hidden, UNKNOWN), employee))
				.containsOnlyKeys(shared).containsValue(new ProjectRef(shared, "Shared", false, false));
		assertThat(directory().viewable(List.of(shared, hidden, UNKNOWN), admin)).containsOnlyKeys(shared, hidden);
		assertThat(directory().viewable(List.of(), employee)).isEmpty();
	}

	@Test
	default void membershipsNameEveryMemberWithTheirProjectRole() {
		CurrentUser owner = person(Role.PROJECT_MANAGER);
		CurrentUser employee = person(Role.EMPLOYEE);
		long first = project(owner, "First");
		long second = project(owner, "Second");
		member(first, employee, "MEMBER");

		assertThat(directory().memberships(List.of(first, second, UNKNOWN))).containsExactlyInAnyOrder(
				new ProjectMembership(first, owner.id(), "OWNER"), new ProjectMembership(first, employee.id(), "MEMBER"),
				new ProjectMembership(second, owner.id(), "OWNER"));
		assertThat(directory().memberUserIds(List.of(first, second))).containsExactlyInAnyOrder(owner.id(), employee.id());
		assertThat(directory().memberships(List.of())).isEmpty();
		assertThat(directory().memberUserIds(List.of())).isEmpty();
		assertThat(directory().liveProjectIds(List.of())).isEmpty();
		assertThat(directory().isMember(first, employee.id())).isTrue();
		assertThat(directory().isMember(second, employee.id())).isFalse();
		assertThat(directory().isMember(UNKNOWN, employee.id())).isFalse();
	}

	@Test
	default void listsLongerThanOneRequestAreComplete() {
		CurrentUser owner = person(Role.PROJECT_MANAGER);
		long id = project(owner, "Last in a long list");
		List<Long> ids = new ArrayList<>(LongStream.rangeClosed(1, IdBatches.MAX_IDS).map(i -> 900_000_000L + i).boxed().toList());
		ids.add(id);

		assertThat(directory().viewable(ids, owner)).containsOnlyKeys(id);
		assertThat(directory().liveProjectIds(ids)).containsExactly(id);
		assertThat(directory().memberUserIds(ids)).containsExactly(owner.id());
	}
}
