package com.taskflow.task.service;

import java.util.List;

import org.springframework.http.HttpStatus;

import com.taskflow.common.error.ApiException;

/** 409 — the task cannot be done yet. Its own code, so that the web app can offer managers to do it anyway. */
class WaitingForTasksException extends ApiException {

	WaitingForTasksException(List<String> openTitles) {
		super(HttpStatus.CONFLICT, "WAITING_FOR_TASKS", message(openTitles));
	}

	private static String message(List<String> titles) {
		String first = "“" + titles.get(0) + "”";
		if (titles.size() == 1) {
			return "This task cannot be done yet: it waits for " + first + ".";
		}
		return "This task cannot be done yet: it waits for " + first + " and " + (titles.size() - 1) + " more.";
	}
}
