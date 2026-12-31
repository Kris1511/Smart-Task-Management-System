package com.taskflow.notification.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

class TaskNotificationServiceTest {

	@Test
	void labelsAreReadable() {
		assertThat(TaskNotificationService.label("TODO")).isEqualTo("To do");
		assertThat(TaskNotificationService.label("IN_REVIEW")).isEqualTo("In review");
		assertThat(TaskNotificationService.label(null)).isEqualTo("unknown");
	}

	@Test
	void changesAreJoinedAsASentence() {
		assertThat(TaskNotificationService.joinChanges(List.of())).isEqualTo("details");
		assertThat(TaskNotificationService.joinChanges(List.of("priority"))).isEqualTo("priority");
		assertThat(TaskNotificationService.joinChanges(List.of("details", "priority", "due date")))
				.isEqualTo("details, priority and due date");
	}
}
