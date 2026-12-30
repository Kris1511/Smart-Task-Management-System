package com.taskflow.project.service;

import org.springframework.beans.factory.DisposableBean;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.taskflow.common.internal.BackgroundSender;
import com.taskflow.notification.api.ProjectEventReceiver;
import com.taskflow.project.api.ProjectMembershipEvent;

/** Tells the notification service about committed changes of memberships. Best effort, see {@link BackgroundSender}. */
@Component
public class MembershipEventSender implements DisposableBean {

	private final ProjectEventReceiver receiver;
	private final BackgroundSender background = new BackgroundSender("membership-events");

	public MembershipEventSender(ProjectEventReceiver receiver) {
		this.receiver = receiver;
	}

	/** {@code fallbackExecution}: removing a member is not one transaction, and publishes when it is done. */
	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
	public void on(ProjectMembershipEvent event) {
		background.send("the " + event.kind() + " event of project " + event.projectId(),
				() -> receiver.membershipChanged(event));
	}

	@Override
	public void destroy() {
		background.close();
	}
}
