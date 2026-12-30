package com.taskflow.common.cache;

/** Hears of every committed change that {@link ProjectCache#projectChanged} is told about. Must return at once. */
@FunctionalInterface
public interface ProjectChangeListener {

	void projectChanged(long projectId);
}
