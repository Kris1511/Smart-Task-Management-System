package com.taskflow.notification.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

class TaskNotificationServiceTest {

	@Test
	void statusLabelsAreReadable() {
		assertThat(TaskNotificationService.statusLabel("TODO")).isEqualTo("To do");
		assertThat(TaskNotificationService.statusLabel("IN_REVIEW")).isEqualTo("In review");
		assertThat(TaskNotificationService.statusLabel(null)).isEqualTo("unknown");
	}

	@Test
	void changesAreJoinedAsASentence() {
		assertThat(TaskNotificationService.joinChanges(List.of())).isEqualTo("details");
		assertThat(TaskNotificationService.joinChanges(List.of("priority"))).isEqualTo("priority");
		assertThat(TaskNotificationService.joinChanges(List.of("details", "priority", "due date")))
				.isEqualTo("details, priority and due date");
	}

	@Test
	void truncationKeepsTheLimitAndNeverSplitsAnEmoji() {
		assertThat(TaskNotificationService.truncate("short", 10)).isEqualTo("short");
		assertThat(TaskNotificationService.truncate("abcdefghijk", 5)).isEqualTo("abcd…");
		String truncated = TaskNotificationService.truncate("abc😀def", 5);
		assertThat(truncated).isEqualTo("abc…").hasSizeLessThanOrEqualTo(5);
	}
}
