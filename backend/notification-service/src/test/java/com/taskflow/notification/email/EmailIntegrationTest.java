package com.taskflow.notification.email;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import com.jayway.jsonpath.JsonPath;
import com.taskflow.common.error.Exceptions.ServiceUnavailableException;
import com.taskflow.common.events.EventKind;
import com.taskflow.common.events.HttpEventDelivery;
import com.taskflow.common.security.Role;
import com.taskflow.notification.email.MailNotSentException.Reason;
import com.taskflow.project.api.ProjectMembershipEvent;
import com.taskflow.task.api.TaskNotificationEvent;
import com.taskflow.testsupport.TestUser;

/** From an event to the email about it. */
@ExtendWith(OutputCaptureExtension.class)
class EmailIntegrationTest extends EmailTestSupport {

	@Autowired
	private EmailSender sender;

	private TestUser pm;
	private TestUser employee;

	@BeforeEach
	void seed() {
		pm = createUser(Role.PROJECT_MANAGER);
		employee = directory.add("Emil Example", Role.EMPLOYEE, true);
	}

	private void assign(long taskId, String title, TestUser assignee) throws Exception {
		send(assigned(taskId, title, pm, assignee));
	}

	/** The wait before an email is sent is over. */
	private void timePasses() {
		jdbc.update("UPDATE email_log SET next_attempt_at = UTC_TIMESTAMP(6) - INTERVAL 1 SECOND WHERE status = 'WAITING'");
	}

	private List<String> states() {
		return jdbc.queryForList("SELECT status FROM email_log ORDER BY id", String.class);
	}

	private Email only() {
		assertThat(mailServer.sent).hasSize(1);
		return mailServer.sent.get(0).email();
	}

	// ---- What is sent ----

	@Test
	void anAssignmentIsAlsoSentByEmailOnceAndAfterAWhile() throws Exception {
		long task = newTaskId();
		assign(task, "Water <the> plants", employee);
		assertThat(sender.sendDue()).as("it waits first").isZero();
		assertThat(states()).containsExactly("WAITING");

		timePasses();
		assertThat(sender.sendDue()).isEqualTo(1);
		assertThat(mailServer.sent.get(0).address()).isEqualTo(employee.getEmail());
		Email email = only();
		assertThat(email.subject()).contains("Water <the> plants").doesNotContain("\n");
		assertThat(email.text()).contains("Hello Emil Example,", "Water <the> plants", "https://app.example.com/tasks/" + task,
				"https://app.example.com/settings");
		assertThat(email.html()).contains("Hello Emil Example,", "Water &lt;the&gt; plants", "href=\"https://app.example.com/tasks/" + task + "\"")
				.doesNotContain("<the>", "{{");
		assertThat(email.text()).doesNotContain("{{");
		assertThat(jdbc.queryForObject("SELECT sent_at IS NOT NULL AND last_error IS NULL AND attempts = 1 FROM email_log", Boolean.class)).isTrue();

		timePasses();
		assertThat(sender.sendDue()).isZero();
		assertThat(mailServer.sent).hasSize(1);
	}

	@Test
	void aNewMembershipLeadsToTheProject() throws Exception {
		mvc.perform(post(EventKind.Paths.MEMBERSHIP).header(HttpEventDelivery.EVENT_ID_HEADER, UUID.randomUUID())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + serviceTokens.token()).contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(new ProjectMembershipEvent(ProjectMembershipEvent.Kind.ADDED, 77, "Garden",
						employee.getId(), pm.getId(), "MEMBER")))).andExpect(status().isNoContent());
		timePasses();
		sender.sendDue();
		assertThat(only().text()).contains("Garden", "https://app.example.com/projects/77");
	}

	@Test
	void whatComesTogetherIsSentTogether() throws Exception {
		assign(newTaskId(), "First of two", employee);
		assign(newTaskId(), "Second of two", employee);
		assign(newTaskId(), "For somebody else", createUser(Role.EMPLOYEE));
		timePasses();
		assertThat(sender.sendDue()).isEqualTo(2);

		Email together = mailServer.sent.stream().filter(s -> s.address().equals(employee.getEmail())).findFirst().orElseThrow().email();
		assertThat(together.subject()).isEqualTo("2 notifications in TaskFlow");
		assertThat(together.text()).contains("First of two", "Second of two").doesNotContain("For somebody else", "more in the app");
	}

	@Test
	void manyAtOnceDoNotMakeAnEndlessEmail() throws Exception {
		for (int i = 1; i <= 12; i++) {
			assign(newTaskId(), "Task number " + i + ".", employee);
		}
		timePasses();
		sender.sendDue();
		assertThat(only().text()).contains("Task number 10.", "And 2 more in the app.").doesNotContain("Task number 11.");
		assertThat(states()).hasSize(12).containsOnly("SENT");
	}

	// ---- What is not sent ----

	@Test
	void whatWasReadInTheMeantimeIsLeftOut() throws Exception {
		assign(newTaskId(), "Already seen", employee);
		String id = json(mvc.perform(as(employee, get("/api/notifications"))).andReturn(), "$.content[0].id");
		mvc.perform(as(employee, patch("/api/notifications/" + id + "/read"))).andExpect(status().is2xxSuccessful());
		assign(newTaskId(), "Still new", employee);
		timePasses();
		sender.sendDue();
		assertThat(only().text()).contains("Still new").doesNotContain("Already seen");
		assertThat(states()).containsExactly("SKIPPED", "SENT");
	}

	private static String json(MvcResult result, String path) throws Exception {
		return JsonPath.read(result.getResponse().getContentAsString(), path).toString();
	}

	@Test
	void onlyWhatConcernsPeopleDirectlyIsSentByEmail() throws Exception {
		send(commented(newTaskId(), "Talk", pm, employee, pm, "Hello"));
		send(new TaskNotificationEvent(TaskNotificationEvent.Kind.STATUS_CHANGED, newTaskId(), "Move", pm.getId(), employee.getId(), null,
				pm.getId(), "TODO", "DONE", List.of()));
		mvc.perform(as(employee, get("/api/notifications"))).andExpect(jsonPath("$.totalElements").value(2));
		assertThat(states()).isEmpty();
	}

	@Test
	void peopleDecideAboutTheirEmails() throws Exception {
		mvc.perform(as(employee, get("/api/notifications/preferences"))).andExpect(status().isOk())
				.andExpect(jsonPath("$[?(@.type=='TASK_ASSIGNED')].email").value(true))
				.andExpect(jsonPath("$[?(@.type=='TASK_COMMENTED')].email").value((Object) null));
		mvc.perform(as(employee, put("/api/notifications/preferences"),
				"{\"preferences\":[{\"type\":\"TASK_ASSIGNED\",\"enabled\":true,\"email\":false}]}")).andExpect(status().isOk())
				.andExpect(jsonPath("$[?(@.type=='TASK_ASSIGNED')].email").value(false))
				.andExpect(jsonPath("$[?(@.type=='TASK_ASSIGNED')].enabled").value(true));
		assign(newTaskId(), "Quietly", employee);
		assertThat(states()).isEmpty();
		mvc.perform(as(employee, get("/api/notifications"))).andExpect(jsonPath("$.totalElements").value(1));

		// An older version of the web app does not know the field: the choice stays.
		mvc.perform(as(employee, put("/api/notifications/preferences"),
				"{\"preferences\":[{\"type\":\"TASK_ASSIGNED\",\"enabled\":true}]}")).andExpect(status().isOk())
				.andExpect(jsonPath("$[?(@.type=='TASK_ASSIGNED')].email").value(false));
		mvc.perform(as(employee, put("/api/notifications/preferences"),
				"{\"preferences\":[{\"type\":\"TASK_ASSIGNED\",\"enabled\":true,\"email\":true}]}")).andExpect(status().isOk());
		assign(newTaskId(), "Loudly", employee);
		assertThat(states()).containsExactly("WAITING");

		mvc.perform(as(employee, put("/api/notifications/preferences"),
				"{\"preferences\":[{\"type\":\"TASK_COMMENTED\",\"enabled\":true,\"email\":true}]}")).andExpect(status().isBadRequest());
	}

	@Test
	void inactiveAccountsGetNothing() throws Exception {
		assign(newTaskId(), "Too late", employee);
		jdbc.update("UPDATE email_log SET recipient_user_id = ?", directory.add(Role.EMPLOYEE, false).getId());
		timePasses();
		assertThat(sender.sendDue()).isZero();
		assertThat(states()).containsExactly("SKIPPED");
		assertThat(mailServer.attempts).isZero();
	}

	@Test
	void anEventThatArrivesTwiceIsOneEmail() throws Exception {
		String body = jsonMapper.writeValueAsString(assigned(newTaskId(), "Once", pm, employee));
		UUID id = UUID.randomUUID();
		for (int i = 0; i < 2; i++) {
			mvc.perform(post(EventKind.Paths.TASK).header(HttpEventDelivery.EVENT_ID_HEADER, id)
					.header(HttpHeaders.AUTHORIZATION, "Bearer " + serviceTokens.token()).contentType(MediaType.APPLICATION_JSON).content(body))
					.andExpect(status().isNoContent());
		}
		assertThat(states()).containsExactly("WAITING");
	}

	// ---- When something goes wrong ----

	@Test
	void whileTheMailServerIsAwayNothingIsLostAndItIsLeftInPeace() throws Exception {
		assign(newTaskId(), "One", employee);
		assign(newTaskId(), "Two", createUser(Role.EMPLOYEE));
		timePasses();
		mailServer.refusing.put("*", Reason.SERVER_UNAVAILABLE);
		assertThatThrownBy(sender::sendDue).isInstanceOf(ServiceUnavailableException.class);
		assertThat(mailServer.attempts).as("the second email is not tried").isEqualTo(1);
		assertThat(states()).containsExactly("WAITING", "WAITING");
		assertThat(sender.sendDue()).as("not at once again").isZero();
		assertThat(mailServer.attempts).isEqualTo(1);

		mailServer.refusing.clear();
		timePasses();
		assertThat(sender.sendDue()).isEqualTo(2);
		assertThat(states()).containsExactly("SENT", "SENT");
	}

	@Test
	void anEmailTheServerPutsOffIsRepeatedForADay(CapturedOutput output) throws Exception {
		assign(newTaskId(), "Later", employee);
		TestUser other = createUser(Role.EMPLOYEE);
		assign(newTaskId(), "Now", other);
		timePasses();
		mailServer.refusing.put(employee.getEmail(), Reason.TRY_LATER);
		assertThat(sender.sendDue()).as("the other one").isEqualTo(1);
		assertThat(states()).containsExactly("WAITING", "SENT");
		assertThat(jdbc.queryForObject("SELECT next_attempt_at > UTC_TIMESTAMP(6) FROM email_log WHERE status = 'WAITING'", Boolean.class)).isTrue();

		timePasses();
		jdbc.update("UPDATE email_log SET created_at = created_at - INTERVAL 25 HOUR WHERE status = 'WAITING'");
		assertThat(sender.sendDue()).isZero();
		assertThat(states()).containsExactly("FAILED", "SENT");
		assertThat(output).contains("Gave up on 1 email(s)").doesNotContain(employee.getEmail(), other.getEmail());
	}

	@Test
	void anEmailTheServerRefusesIsNotRepeated() throws Exception {
		assign(newTaskId(), "Refused", employee);
		assign(newTaskId(), "Fine", createUser(Role.EMPLOYEE));
		timePasses();
		mailServer.refusing.put(employee.getEmail(), Reason.FINAL);
		assertThat(sender.sendDue()).isEqualTo(1);
		assertThat(states()).containsExactly("FAILED", "SENT");
		timePasses();
		assertThat(sender.sendDue()).isZero();
		assertThat(mailServer.attempts).isEqualTo(2);
	}

	@Test
	void anInterruptedEmailIsNotSentAgainBecauseItMayHaveArrived() throws Exception {
		assign(newTaskId(), "Half-way", employee);
		jdbc.update("UPDATE email_log SET status = 'SENDING', next_attempt_at = UTC_TIMESTAMP(6) + INTERVAL 5 MINUTE");
		sender.sendDue();
		assertThat(states()).as("somebody may still be at it").containsExactly("SENDING");
		jdbc.update("UPDATE email_log SET next_attempt_at = UTC_TIMESTAMP(6) - INTERVAL 1 SECOND");
		sender.sendDue();
		assertThat(states()).containsExactly("FAILED");
		assertThat(mailServer.attempts).isZero();
	}

	@Test
	void whileTheAuthServiceIsAwayTheEmailsWait() throws Exception {
		assign(newTaskId(), "Patience", employee);
		timePasses();
		directory.setReachable(false);
		try {
			assertThatThrownBy(sender::sendDue).isInstanceOf(ServiceUnavailableException.class);
		} finally {
			directory.setReachable(true);
		}
		assertThat(states()).containsExactly("WAITING");
		assertThat(sender.sendDue()).isEqualTo(1);
	}

	@Test
	void instancesThatSendAtTheSameTimeSendNothingTwice() throws Exception {
		List<TestUser> people = new ArrayList<>();
		for (int i = 0; i < 8; i++) {
			people.add(createUser(Role.EMPLOYEE));
			assign(newTaskId(), "Race", people.get(i));
		}
		timePasses();
		int instances = 4;
		CountDownLatch start = new CountDownLatch(1);
		ExecutorService threads = Executors.newFixedThreadPool(instances);
		try {
			List<Future<Integer>> results = new ArrayList<>();
			for (int i = 0; i < instances; i++) {
				results.add(threads.submit(() -> {
					start.await();
					return sender.sendDue();
				}));
			}
			start.countDown();
			int sent = 0;
			for (Future<Integer> result : results) {
				sent += result.get(30, TimeUnit.SECONDS);
			}
			assertThat(sent).isEqualTo(8);
		} finally {
			threads.shutdownNow();
		}
		assertThat(mailServer.sent).extracting(Sent::address)
				.containsExactlyInAnyOrderElementsOf(people.stream().map(TestUser::getEmail).toList());
	}
}
