package com.taskflow.notification.email;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;

import com.taskflow.notification.email.MailNotSentException.Reason;
import com.taskflow.support.IntegrationTestSupport;

/** A service that can send emails, with a stand-in for the mail server. {@link SmtpMailerTest} tests the way to a real one. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = { "taskflow.mail.host=mail.test",
		"taskflow.mail.from=no-reply@example.com", "taskflow.mail.app-url=https://app.example.com/", "taskflow.mail.delay=1h" })
@Import(EmailTestSupport.Config.class)
abstract class EmailTestSupport extends IntegrationTestSupport {

	record Sent(String address, Email email) {
	}

	static class RecordingMailer implements Mailer {

		final List<Sent> sent = new CopyOnWriteArrayList<>();
		/** By address; {@code *} = everybody. */
		final Map<String, Reason> refusing = new ConcurrentHashMap<>();
		int attempts;

		@Override
		public synchronized void send(String address, Email email) throws MailNotSentException {
			attempts++;
			Reason reason = refusing.getOrDefault(address, refusing.get("*"));
			if (reason != null) {
				throw new MailNotSentException(reason, "Test: " + reason, null);
			}
			sent.add(new Sent(address, email));
		}
	}

	@TestConfiguration(proxyBeanMethods = false)
	static class Config {

		@Bean
		@Primary
		RecordingMailer recordingMailer() {
			return new RecordingMailer();
		}
	}

	@Autowired
	protected RecordingMailer mailServer;

	@BeforeEach
	void forgetEarlierEmails() {
		jdbc.update("DELETE FROM email_log");
		mailServer.sent.clear();
		mailServer.refusing.clear();
		mailServer.attempts = 0;
	}
}
