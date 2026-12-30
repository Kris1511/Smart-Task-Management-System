package com.taskflow.task.api;

/** Task totals of one project: all live tasks, those DONE, and unfinished tasks past their due time. */
public record ProjectTaskCounts(long total, long done, long overdue) {

	public long open() {
		return total - done;
	}
}
