package com.taskflow.task.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.taskflow.auth.api.UserSummary;
import com.taskflow.common.security.Role;

class MentionsTest {

	private static final List<UserSummary> PEOPLE = List.of(person(1, "Ann Lee"), person(2, "Ann Leeds"), person(3, "José Müller"),
			person(4, "Sam"), person(5, "Sam"), person(6, "O'Neil-Smith Jo"));

	private static UserSummary person(long id, String name) {
		return new UserSummary(id, name, id + "@test.local", null, Role.EMPLOYEE, true);
	}

	private static List<String> found(String text) {
		return Mentions.in(text, PEOPLE).stream().map(m -> m.getUserId() + ":" + m.getName()).toList();
	}

	@Test
	void fullNamesAfterAnAtSignAreFound() {
		assertThat(found("@Ann Lee, can you check? And @José Müller.")).containsExactly("1:Ann Lee", "3:José Müller");
		assertThat(found("(@o'neil-smith jo)")).containsExactly("6:o'neil-smith jo"); // as written
		assertThat(found("@Ann Lee and again @Ann Lee")).containsExactly("1:Ann Lee");
	}

	@Test
	void theLongestNameCountsAndSharedNamesMeanEverybody() {
		assertThat(found("@Ann Leeds")).containsExactly("2:Ann Leeds");
		assertThat(found("@Ann Lee's")).containsExactly("1:Ann Lee");
		assertThat(found("@sam!")).containsExactlyInAnyOrder("4:sam", "5:sam");
	}

	@Test
	void otherAtSignsMeanNobody() {
		assertThat(found("mail ann@Sam.example, @ Sam, @Samuel, @Ann, @, Ann Lee, a@")).isEmpty();
		assertThat(Mentions.in("@Ann Lee", List.of())).isEmpty();
	}
}
