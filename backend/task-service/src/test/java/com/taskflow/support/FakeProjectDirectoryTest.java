package com.taskflow.support;

import java.time.LocalDate;
import java.util.concurrent.atomic.AtomicLong;

import com.taskflow.common.security.CurrentUser;
import com.taskflow.common.security.Role;
import com.taskflow.project.api.ProjectDirectory;
import com.taskflow.testsupport.ProjectDirectoryContract;

/** The fake must follow the project service's rules, or every task access test built on it would prove nothing. */
class FakeProjectDirectoryTest implements ProjectDirectoryContract {

	private final FakeProjectDirectory fake = new FakeProjectDirectory();
	private final AtomicLong nextUser = new AtomicLong();

	@Override
	public ProjectDirectory directory() {
		return fake;
	}

	@Override
	public CurrentUser person(Role role) {
		return new CurrentUser(nextUser.incrementAndGet(), role);
	}

	@Override
	public long project(CurrentUser owner, String name, String status, LocalDate start, LocalDate end) {
		return fake.create(owner.id(), name, status, start, end);
	}

	@Override
	public void member(long projectId, CurrentUser user, String projectRole) {
		fake.setMember(projectId, user.id(), projectRole);
	}

	@Override
	public void archive(long projectId) {
		fake.archive(projectId);
	}
}
