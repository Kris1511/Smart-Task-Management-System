package com.taskflow.notification.email;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.taskflow.notification.email.EmailSettings.Security;

class EmailSettingsTest {

	static EmailSettings settings(String host, int port, String username, String password, Security security, String from,
			String appUrl) {
		return new EmailSettings(host, port, username, password, security, from, appUrl, Duration.ofSeconds(30), Duration.ofHours(24));
	}

	@Test
	void withoutAHostThereAreNoEmailsAndNothingElseIsNeeded() {
		assertThat(settings("", 587, "", "", Security.STARTTLS, "", "").enabled()).isFalse();
		assertThat(settings("mail.example.com", 587, "user", "secret", Security.STARTTLS, "TaskFlow <no-reply@example.com>",
				"https://app.example.com/")).satisfies(settings -> {
					assertThat(settings.enabled()).isTrue();
					assertThat(settings.appUrl()).isEqualTo("https://app.example.com");
					assertThat(settings.toString()).doesNotContain("secret", "user");
				});
	}

	@ParameterizedTest
	@CsvSource(textBlock = """
			'',              https://app.example.com, '',   '',     STARTTLS, MAIL_FROM
			TaskFlow,        https://app.example.com, '',   '',     STARTTLS, MAIL_FROM
			'a@x.de, b@x.de', https://app.example.com, '',  '',     STARTTLS, MAIL_FROM
			a@x.de,          '',                      '',   '',     STARTTLS, APP_URL
			a@x.de,          app.example.com,         '',   '',     STARTTLS, APP_URL
			a@x.de,          javascript:alert(1),     '',   '',     STARTTLS, APP_URL
			a@x.de,          https://app.example.com, user, '',     STARTTLS, MAIL_PASSWORD
			a@x.de,          https://app.example.com, '',   secret, STARTTLS, MAIL_USERNAME
			a@x.de,          https://app.example.com, user, secret, NONE,     MAIL_SECURITY
			""")
	void wrongSettingsStopTheStartAndNameTheVariable(String from, String appUrl, String username, String password, Security security,
			String named) {
		assertThatIllegalArgumentException()
				.isThrownBy(() -> settings("mail.example.com", 587, username, password, security, from, appUrl))
				.withMessageContaining(named).satisfies(e -> assertThat(e.getMessage()).doesNotContain("secret"));
	}
}
