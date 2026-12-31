package com.taskflow.notification.email;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;

import com.taskflow.auth.api.UserDirectory;
import com.taskflow.auth.api.UserSummary;
import com.taskflow.common.Texts;
import com.taskflow.common.error.Exceptions.ServiceUnavailableException;
import com.taskflow.notification.email.EmailRenderer.Section;
import com.taskflow.notification.email.QueuedEmail.Status;
import com.taskflow.notification.entity.Notification;
import com.taskflow.notification.repository.NotificationRepository;

/**
 * Sends the {@link EmailQueue}. What waits for the same person goes out as one email; what they have read in the meantime is
 * left out. An email is never sent twice: when it is not certain that the mail server did not take it, it is not repeated.
 */
@Service
public class EmailSender {

	private static final Logger log = LoggerFactory.getLogger(EmailSender.class);

	private static final int MAX_SECTIONS = 10;
	private static final int MAX_SUBJECT = 120;
	/** The mail server's time limits add up to less. */
	private static final Duration SENDING_TIME = Duration.ofMinutes(10);
	/** How long one run may go on; {@link EmailScheduler} holds the lock a little longer. */
	static final Duration WORK_TIME = Duration.ofMinutes(4);
	private static final Duration SERVER_RETRY = Duration.ofMinutes(2);
	private static final Duration LONGEST_RETRY = Duration.ofHours(1);

	private final EmailRepository emails;
	private final NotificationRepository notifications;
	private final UserDirectory users;
	private final EmailRenderer renderer;
	private final Mailer mailer;
	private final EmailSettings settings;
	private final Clock clock;

	EmailSender(EmailRepository emails, NotificationRepository notifications, UserDirectory users, EmailRenderer renderer,
			Mailer mailer, EmailSettings settings, Clock clock) {
		this.emails = emails;
		this.notifications = notifications;
		this.users = users;
		this.renderer = renderer;
		this.mailer = mailer;
		this.settings = settings;
		this.clock = clock;
	}

	/**
	 * Sends the emails that are due; returns how many.
	 *
	 * @throws ServiceUnavailableException if the mail server or the auth service is away. Nothing is lost, the emails wait
	 */
	public int sendDue() {
		Instant start = Instant.now(clock);
		int interrupted = emails.failInterrupted(start, "Interrupted while sending; the email may have arrived");
		if (interrupted > 0) {
			log.warn("{} email(s) were interrupted while being sent and are not repeated", interrupted);
		}
		List<Long> recipients = emails.findRecipientsDue(start, Limit.of(100));
		if (recipients.isEmpty()) {
			return 0;
		}
		Map<Long, UserSummary> people = users.findByIds(new HashSet<>(recipients));
		int sent = 0;
		for (long recipient : recipients) {
			if (Instant.now(clock).isAfter(start.plus(WORK_TIME))) {
				break; // the next run goes on
			}
			if (sendTo(recipient, people.get(recipient))) {
				sent++;
			}
		}
		if (sent > 0) {
			log.info("Sent {} email(s)", sent);
		}
		return sent;
	}

	private boolean sendTo(long recipient, UserSummary person) {
		Instant now = Instant.now(clock);
		List<QueuedEmail> mine = emails.findByRecipientUserIdAndStatusOrderById(recipient, Status.WAITING).stream()
				.filter(e -> emails.claim(e.getId(), now.plus(SENDING_TIME)) == 1).toList();
		if (mine.isEmpty()) {
			return false; // another instance has them
		}
		List<Long> ids = mine.stream().map(QueuedEmail::getId).toList();
		if (person == null || !person.active()) {
			emails.finish(ids, Status.SKIPPED, null, "The account is not active");
			return false;
		}
		List<Notification> unread = notifications.findAllById(mine.stream().map(QueuedEmail::getNotificationId).toList()).stream()
				.filter(n -> !n.isRead()).toList();
		List<Long> toSend = idsFor(mine, unread);
		List<Long> read = ids.stream().filter(id -> !toSend.contains(id)).toList();
		if (!read.isEmpty()) {
			emails.finish(read, Status.SKIPPED, null, "Already read");
		}
		if (unread.isEmpty()) {
			return false;
		}
		try {
			mailer.send(person.email(), compose(person, unread));
			emails.finish(toSend, Status.SENT, Instant.now(clock), null);
			return true;
		} catch (MailNotSentException e) {
			failed(mine.stream().filter(m -> toSend.contains(m.getId())).toList(), e);
		} catch (RuntimeException e) {
			log.error("An email for user {} could not be created", recipient, e);
			emails.finish(toSend, Status.FAILED, null, "The email could not be created");
		}
		return false;
	}

	private static List<Long> idsFor(List<QueuedEmail> all, List<Notification> unread) {
		List<Long> notificationIds = unread.stream().map(Notification::getId).toList();
		return all.stream().filter(e -> notificationIds.contains(e.getNotificationId())).map(QueuedEmail::getId).toList();
	}

	private Email compose(UserSummary person, List<Notification> notifications) {
		List<Section> sections = notifications.stream().limit(MAX_SECTIONS)
				.map(n -> new Section(n.getTitle(), oneLine(n.getMessage()), button(n), path(n))).toList();
		String subject = notifications.size() == 1 ? Texts.shorten(oneLine(notifications.get(0).getMessage()), MAX_SUBJECT)
				: notifications.size() + " notifications in TaskFlow";
		int more = notifications.size() - sections.size();
		return renderer.render(subject, "Hello " + oneLine(person.fullName()) + ",", sections,
				more == 0 ? "" : "And " + more + " more in the app.");
	}

	private static String button(Notification notification) {
		return Notification.REFERENCE_PROJECT.equals(notification.getReferenceType()) ? "Open project" : "Open task";
	}

	private static String path(Notification notification) {
		return (Notification.REFERENCE_PROJECT.equals(notification.getReferenceType()) ? "/projects/" : "/tasks/")
				+ notification.getReferenceId();
	}

	private static String oneLine(String text) {
		return text.strip().replaceAll("\\s+", " ");
	}

	private void failed(List<QueuedEmail> claimed, MailNotSentException e) {
		Instant now = Instant.now(clock);
		List<Long> ids = claimed.stream().map(QueuedEmail::getId).toList();
		Instant oldest = now.minus(settings.giveUpAfter());
		switch (e.reason()) {
			case FINAL -> {
				log.warn("An email was not sent: {}", e.getMessage());
				emails.finish(ids, Status.FAILED, null, e.getMessage());
			}
			case TRY_LATER -> {
				log.warn("An email was not sent yet: {}", e.getMessage());
				Duration wait = SERVER_RETRY.multipliedBy(claimed.get(0).getAttempts() + 1L);
				emails.repeat(ids, now.plus(wait.compareTo(LONGEST_RETRY) < 0 ? wait : LONGEST_RETRY), e.getMessage());
				giveUp(oldest);
			}
			case SERVER_UNAVAILABLE -> {
				log.warn("No emails for the next {} s: {}", SERVER_RETRY.toSeconds(), e.getMessage());
				emails.repeat(ids, now.plus(SERVER_RETRY), e.getMessage());
				giveUp(oldest);
				emails.postponeAll(now.plus(SERVER_RETRY));
				throw new ServiceUnavailableException();
			}
		}
	}

	private void giveUp(Instant createdBefore) {
		int number = emails.giveUp(createdBefore);
		if (number > 0) {
			log.error("Gave up on {} email(s) that the mail server did not take for too long", number);
		}
	}
}
