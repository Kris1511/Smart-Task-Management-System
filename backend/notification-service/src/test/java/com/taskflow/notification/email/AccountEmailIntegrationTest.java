package com.taskflow.notification.email;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

import com.taskflow.common.security.Role;
import com.taskflow.notification.api.AccountEmail;
import com.taskflow.notification.api.AccountEmail.Kind;
import com.taskflow.notification.api.AccountEmails;
import com.taskflow.notification.api.HttpAccountEmails;
import com.taskflow.notification.email.MailNotSentException.Reason;
import com.taskflow.testsupport.LocalServiceClient;

/** Contract test: what the auth service really sends ({@link HttpAccountEmails}) against the real endpoint, up to the finished email. */
@ExtendWith(OutputCaptureExtension.class)
class AccountEmailIntegrationTest extends EmailTestSupport {

	@LocalServerPort
	private int port;

	@Autowired
	private RestClient.Builder restClient;

	private AccountEmails authService() {
		return new HttpAccountEmails(LocalServiceClient.create("notification", port, restClient, serviceTokens, jsonMapper));
	}

	private static AccountEmail email(Kind kind, String secret, Duration valid) {
		return new AccountEmail(kind, 7, "anna@example.com", "Anna <b>Größe</b>", secret, Instant.now().plus(valid));
	}

	private Email received() {
		await().atMost(Duration.ofSeconds(10)).until(() -> !mailServer.sent.isEmpty());
		assertThat(mailServer.sent).hasSize(1);
		assertThat(mailServer.sent.get(0).address()).isEqualTo("anna@example.com");
		return mailServer.sent.get(0).email();
	}

	private Map<String, Object> logged() {
		await().atMost(Duration.ofSeconds(10)).until(() -> jdbc.queryForObject("SELECT COUNT(*) FROM email_log", Integer.class) == 1);
		return jdbc.queryForMap("SELECT * FROM email_log");
	}

	@Test
	void theCodeArrivesAtOnce() {
		assertThatCode(() -> authService().requireAvailable()).doesNotThrowAnyException();
		authService().send(email(Kind.SIGN_IN_CODE, "048291", Duration.ofMinutes(10)));

		Email email = received();
		assertThat(email.subject()).doesNotContain("048291");
		assertThat(email.text()).contains("Hello Anna <b>Größe</b>,", "048291", "It is valid for 10 minutes.", "somebody else knows your password",
				"cannot be switched off").doesNotContain("{{", "/settings");
		assertThat(email.html()).contains("Hello Anna &lt;b&gt;", "048291").doesNotContain("<b>Gr", "{{", "/settings");
	}

	@Test
	void theLinkLeadsToTheWebAppAndKeepsTheTokenFromServers() {
		authService().send(email(Kind.PASSWORD_RESET, "a-Token_1", Duration.ofMinutes(30)));

		Email email = received();
		assertThat(email.text()).contains("https://app.example.com/reset-password#token=a-Token_1", "It is valid for 30 minutes.");
		assertThat(email.html()).contains("href=\"https://app.example.com/reset-password#token=a-Token_1\"").doesNotContain("{{", "/settings");
	}

	@Test
	void everyKindHasItsText() {
		authService().send(email(Kind.TWO_FACTOR_CODE, "123456", Duration.ofMinutes(10)));
		authService().send(email(Kind.PASSWORD_CHANGED, null, Duration.ofHours(1)));
		authService().send(email(Kind.TWO_FACTOR_OFF, null, Duration.ofHours(1)));

		await().atMost(Duration.ofSeconds(10)).until(() -> mailServer.sent.size() == 3);
		assertThat(mailServer.sent).extracting(s -> s.email().subject()).containsExactlyInAnyOrder("Your code to turn on two-factor sign-in",
				"Your TaskFlow password was changed", "Two-factor sign-in was turned off");
		assertThat(mailServer.sent).allSatisfy(s -> assertThat(s.email().text() + s.email().html())
				.contains("Hello Anna").doesNotContain("{{", "null"));
	}

	@Test
	void onlyThatItWasSentIsStoredAndNothingSecretIsLogged(CapturedOutput output) {
		authService().send(email(Kind.PASSWORD_RESET, "very-secret-token", Duration.ofMinutes(30)));

		Map<String, Object> row = logged();
		assertThat(row).containsEntry("kind", "PASSWORD_RESET").containsEntry("status", "SENT").containsEntry("recipient_user_id", 7L)
				.containsEntry("notification_id", null).containsEntry("attempts", 1);
		assertThat(row.toString() + output.getAll()).doesNotContain("very-secret-token", "anna@example.com", "Größe");
	}

	@Test
	void administratorsSeeHowManyWereSent() throws Exception {
		authService().send(email(Kind.SIGN_IN_CODE, "048291", Duration.ofMinutes(10)));
		logged();
		mailServer.refusing.put("*", Reason.FINAL);
		authService().send(email(Kind.SIGN_IN_CODE, "048291", Duration.ofMinutes(10)));
		await().atMost(Duration.ofSeconds(10)).until(() -> jdbc.queryForObject("SELECT COUNT(*) FROM email_log", Integer.class) == 2);

		mvc.perform(as(createUser(Role.ADMIN), get("/api/system/status"))).andExpect(status().isOk())
				.andExpect(jsonPath("$.email.accountSentToday").value(1))
				.andExpect(jsonPath("$.email.accountFailedToday").value(1))
				.andExpect(jsonPath("$.email.sentToday").value(0))
				.andExpect(jsonPath("$.email.failedToday").value(0));
	}

	@Test
	void onlyServicesMaySendThemAndNothingInvalid() throws Exception {
		String valid = jsonMapper.writeValueAsString(email(Kind.SIGN_IN_CODE, "048291", Duration.ofMinutes(10)));
		mvc.perform(post(HttpAccountEmails.PATH).contentType(MediaType.APPLICATION_JSON).content(valid)).andExpect(status().isUnauthorized());
		mvc.perform(as(createUser(Role.ADMIN), post(HttpAccountEmails.PATH), valid)).andExpect(status().isUnauthorized());
		mvc.perform(get(HttpAccountEmails.PATH)).andExpect(status().isUnauthorized());

		for (String body : List.of("{}", valid.replace("anna@example.com", "nobody"), valid.replace("SIGN_IN_CODE", "ADVERTISEMENT"))) {
			mvc.perform(post(HttpAccountEmails.PATH).header(HttpHeaders.AUTHORIZATION, "Bearer " + serviceTokens.token())
					.contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());
		}
		assertThat(mailServer.attempts).isZero();
	}

	/** Header injection: a name with line breaks must stay one line. */
	@Test
	void aStrangeNameDoesNoHarm() {
		authService().send(new AccountEmail(Kind.PASSWORD_CHANGED, 7, "anna@example.com", "Anna\r\nBcc: x@evil.test {{note}}", null,
				Instant.now().plusSeconds(60)));

		assertThat(received().text()).contains("Hello Anna Bcc: x@evil.test {{note}},");
	}
}
