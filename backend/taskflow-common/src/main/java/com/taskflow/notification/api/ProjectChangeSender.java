package com.taskflow.notification.api;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import com.taskflow.common.cache.ProjectChangeListener;
import com.taskflow.common.internal.BackgroundSender;

/**
 * Passes changes of projects on to the notification service, which signals the people looking at them. While a signal
 * for a project waits to be sent, further changes of it need none of their own.
 */
public class ProjectChangeSender implements ProjectChangeListener, AutoCloseable {

	private final ProjectEventReceiver receiver;
	private final BackgroundSender background = new BackgroundSender("project-changes");
	private final Set<Long> waiting = ConcurrentHashMap.newKeySet();

	public ProjectChangeSender(ProjectEventReceiver receiver) {
		this.receiver = receiver;
	}

	@Override
	public void projectChanged(long projectId) {
		if (!waiting.add(projectId)) {
			return;
		}
		boolean queued = background.send("the change signal of project " + projectId, () -> {
			waiting.remove(projectId); // first: a change from here on may be missing in what people load now
			receiver.projectChanged(projectId);
		});
		if (!queued) {
			waiting.remove(projectId);
		}
	}

	@Override
	public void close() {
		background.close();
	}
}
