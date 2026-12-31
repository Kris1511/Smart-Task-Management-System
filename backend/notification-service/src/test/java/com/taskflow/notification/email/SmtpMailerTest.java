package com.taskflow.notification.email;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse.BodyHandlers;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;

import com.jayway.jsonpath.JsonPath;
import com.taskflow.notification.email.EmailSettings.Security;
import com.taskflow.notification.email.MailNotSentException.Reason;

/** {@link SmtpMailer} against a real mail server that only collects, the same as in infrastructure/docker-compose.yml. */
class SmtpMailerTest {

	private static final GenericContainer<?> MAILBOX = new GenericContainer<>(DockerImageName.parse("axllent/mailpit:v1.35.1"))
			.withExposedPorts(1025, 8025).withEnv("MP_ENABLE_CHAOS", "true").waitingFor(Wait.forHttp("/readyz").forPort(8025));

	private static final Email EMAIL = new Email("Größe geändert – “Büro”", "<p>Über <b>uns</b></p>", "Über uns\n");

	private final HttpClient http = HttpClient.newHttpClient();
	private final SmtpMailer mailer = mailer(MAILBOX.getMappedPort(1025), Security.NONE);

	@BeforeAll
	static void start() {
		MAILBOX.start();
	}

	@AfterAll
	static void stop() {
		MAILBOX.stop();
	}

	@BeforeEach
	void emptyMailbox() throws Exception {
		call("DELETE", "/api/v1/messages", "{}");
		serverAnswers("Recipient", 451, 0);
	}

	private static SmtpMailer mailer(int port, Security security) {
		return new SmtpMailer(EmailSettingsTest.settings(MAILBOX.getHost(), port, "", "", security,
				"TaskFlow <no-reply@example.com>", "https://app.example.com"));
	}

	private String call(String method, String path, String body) throws Exception {
		return http.send(HttpRequest.newBuilder(URI.create("http://" + MAILBOX.getHost() + ":" + MAILBOX.getMappedPort(8025) + path))
				.header("Content-Type", "application/json").method(method, BodyPublishers.ofString(body)).build(), BodyHandlers.ofString()).body();
	}

	/** Lets the server refuse with this number: at the "Sender" or the "Recipient". */
	private void serverAnswers(String where, int code, int percent) throws Exception {
		call("PUT", "/api/v1/chaos", "{\"" + where + "\":{\"ErrorCode\":" + code + ",\"Probability\":" + percent + "}}");
	}

	private MailNotSentException refused(SmtpMailer mailer) {
		MailNotSentException refused = catchThrowableOfType(MailNotSentException.class, () -> mailer.send("anna@example.com", EMAIL));
		assertThat(refused).isNotNull();
		assertThat(refused.getMessage()).as("no personal data in logs").doesNotContain("anna");
		return refused;
	}

	private int received() throws Exception {
		return JsonPath.read(call("GET", "/api/v1/messages", ""), "$.total");
	}

	@Test
	void theEmailArrivesAsHtmlAndAsText() throws Exception {
		mailer.send("anna@example.com", EMAIL);

		String message = call("GET", "/api/v1/message/latest", "");
		assertThat((String) JsonPath.read(message, "$.From.Address")).isEqualTo("no-reply@example.com");
		assertThat((String) JsonPath.read(message, "$.From.Name")).isEqualTo("TaskFlow");
		assertThat((Integer) JsonPath.read(message, "$.To.length()")).isEqualTo(1);
		assertThat((String) JsonPath.read(message, "$.To[0].Address")).isEqualTo("anna@example.com");
		assertThat((String) JsonPath.read(message, "$.Subject")).isEqualTo(EMAIL.subject());
		assertThat((String) JsonPath.read(message, "$.HTML")).contains("<p>Über <b>uns</b></p>");
		assertThat((String) JsonPath.read(message, "$.Text")).contains("Über uns");
		assertThat(call("GET", "/api/v1/message/latest/headers", "")).contains("auto-generated");
	}

	@Test
	void aServerThatIsAwayIsNotTheFaultOfTheEmail() {
		assertThat(refused(mailer(1, Security.NONE)).reason()).isEqualTo(Reason.SERVER_UNAVAILABLE);
	}

	@Test
	void nothingIsSentWithoutEncryptionUnlessThatIsWanted() throws Exception {
		assertThat(refused(mailer(MAILBOX.getMappedPort(1025), Security.STARTTLS)).reason()).isEqualTo(Reason.SERVER_UNAVAILABLE);
		assertThat(refused(mailer(MAILBOX.getMappedPort(1025), Security.TLS)).reason()).isEqualTo(Reason.SERVER_UNAVAILABLE);
		assertThat(received()).isZero();
	}

	@Test
	void theServersAnswerDecidesWhetherToTryAgain() throws Exception {
		serverAnswers("Recipient", 451, 100);
		assertThat(refused(mailer)).satisfies(e -> {
			assertThat(e.reason()).isEqualTo(Reason.TRY_LATER);
			assertThat(e.getMessage()).contains("451");
		});
		serverAnswers("Recipient", 550, 100);
		assertThat(refused(mailer)).satisfies(e -> {
			assertThat(e.reason()).isEqualTo(Reason.FINAL);
			assertThat(e.getMessage()).contains("550");
		});
		serverAnswers("Sender", 421, 100);
		assertThat(refused(mailer).reason()).isEqualTo(Reason.TRY_LATER);
		assertThat(received()).isZero();
	}
}
