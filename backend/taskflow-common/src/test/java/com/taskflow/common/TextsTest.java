package com.taskflow.common;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TextsTest {

	@Test
	void shorteningKeepsTheLimitAndNeverSplitsAnEmoji() {
		assertThat(Texts.shorten("short", 10)).isEqualTo("short");
		assertThat(Texts.shorten("abcdefghijk", 5)).isEqualTo("abcd…");
		String shortened = Texts.shorten("abc😀def", 5);
		assertThat(shortened).isEqualTo("abc…").hasSizeLessThanOrEqualTo(5);
	}

	@Test
	void nothingStaysNothing() {
		assertThat(Texts.shorten(null, 5)).isNull();
	}

	@Test
	void labels() {
		assertThat(Texts.label("IN_PROGRESS")).isEqualTo("In progress");
		assertThat(Texts.label("TODO")).isEqualTo("To do");
		assertThat(Texts.label("DONE")).isEqualTo("Done");
	}
}
