package com.taskflow.notification.email;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.RestClient;

import com.taskflow.common.error.ApiException;
import com.taskflow.notification.api.AccountEmail;
import com.taskflow.notification.api.AccountEmail.Kind;
import com.taskflow.notification.api.AccountEmails;
import com.taskflow.notification.api.HttpAccountEmails;
import com.taskflow.support.IntegrationTestSupport;
import com.taskflow.testsupport.LocalServiceClient;

/** Without a mail server the auth service hears so, and can tell people instead of letting them wait for an email. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AccountEmailsNotSetUpTest extends IntegrationTestSupport {

	@LocalServerPort
	private int port;

	@Autowired
	private RestClient.Builder restClient;

	@Test
	void theReasonReachesTheAuthService() {
		AccountEmails emails = new HttpAccountEmails(LocalServiceClient.create("notification", port, restClient, serviceTokens, jsonMapper));

		for (ThrowingCallable call : new ThrowingCallable[] { emails::requireAvailable, () -> emails.send(new AccountEmail(
				Kind.SIGN_IN_CODE, 7, "anna@example.com", "Anna", "123456", Instant.now().plusSeconds(600))) }) {
			assertThatThrownBy(call).isInstanceOfSatisfying(ApiException.class, e -> {
				assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT);
				assertThat(e.getCode()).isEqualTo(AccountEmails.NOT_SET_UP);
				assertThat(e.getMessage()).contains("no mail server is set up");
			});
		}
	}
}
