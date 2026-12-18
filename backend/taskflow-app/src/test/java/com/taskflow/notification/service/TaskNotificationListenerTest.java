package com.taskflow.notification.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

class TaskNotificationListenerTest {

	@Test
	void statusLabelsAreReadable() {
		assertThat(TaskNotificationListener.statusLabel("TODO")).isEqualTo("To do");
		assertThat(TaskNotificationListener.statusLabel("IN_REVIEW")).isEqualTo("In review");
		assertThat(TaskNotificationListener.statusLabel(null)).isEqualTo("unknown");
	}

	@Test
	void changesAreJoinedAsASentence() {
		assertThat(TaskNotificationListener.joinChanges(List.of())).isEqualTo("details");
		assertThat(TaskNotificationListener.joinChanges(List.of("priority"))).isEqualTo("priority");
		assertThat(TaskNotificationListener.joinChanges(List.of("details", "priority", "due date")))
				.isEqualTo("details, priority and due date");
	}

	@Test
	void truncationKeepsTheLimitAndNeverSplitsAnEmoji() {
		assertThat(TaskNotificationListener.truncate("short", 10)).isEqualTo("short");
		assertThat(TaskNotificationListener.truncate("abcdefghijk", 5)).isEqualTo("abcd…");
		String truncated = TaskNotificationListener.truncate("abc😀def", 5);
		assertThat(truncated).isEqualTo("abc…").hasSizeLessThanOrEqualTo(5);
	}
}
