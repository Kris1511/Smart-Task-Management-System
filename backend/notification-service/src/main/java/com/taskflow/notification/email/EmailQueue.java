package com.taskflow.notification.email;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.taskflow.notification.email.QueuedEmail.Status;
import com.taskflow.notification.entity.Notification;
import com.taskflow.notification.entity.NotificationType;
import com.taskflow.notification.repository.NotificationMuteRepository;

/** The emails that are to be sent. {@link EmailSender} sends them in the background, so nobody waits for a mail server. */
@Component
public class EmailQueue {

	private final EmailRepository emails;
	private final NotificationMuteRepository mutes;
	private final EmailSettings settings;
	private final Clock clock;

	/**
	 * Counts notifications, of which several can share one email, and separately the emails about accounts.
	 *
	 * @param configured   false if no mail server is set up; no emails are created then
	 * @param sentToday    in the last 24 hours, like all that follow
	 * @param accountSentToday codes, links and warnings
	 */
	public record EmailStatus(boolean configured, long waiting, long sentToday, long failedToday, long accountSentToday,
			long accountFailedToday) {
	}

	EmailQueue(EmailRepository emails, NotificationMuteRepository mutes, EmailSettings settings, Clock clock) {
		this.emails = emails;
		this.mutes = mutes;
		this.settings = settings;
		this.clock = clock;
	}

	/**
	 * Adds an email for each of the notifications that is sent by email and whose recipient wants that. Belongs to the
	 * transaction that stores the notifications.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public void add(Collection<Notification> stored) {
		if (!settings.enabled()) {
			return;
		}
		Instant now = Instant.now(clock);
		Map<NotificationType, List<Notification>> byType = stored.stream().filter(n -> n.getType().isEmailed())
				.collect(Collectors.groupingBy(Notification::getType));
		byType.forEach((type, notifications) -> {
			Set<Long> unwanted = mutes.findUsersWithoutEmail(type,
					notifications.stream().map(Notification::getRecipientUserId).collect(Collectors.toSet()));
			emails.saveAll(notifications.stream().filter(n -> !unwanted.contains(n.getRecipientUserId()))
					.map(n -> new QueuedEmail(n.getId(), n.getRecipientUserId(), now, now.plus(settings.delay()))).toList());
		});
	}

	@Transactional(readOnly = true)
	public EmailStatus status() {
		Instant yesterday = Instant.now(clock).minus(Duration.ofDays(1));
		return new EmailStatus(settings.enabled(), emails.countByStatus(Status.WAITING),
				emails.countByKindAndStatusAndCreatedAtAfter(QueuedEmail.NOTIFICATION, Status.SENT, yesterday),
				emails.countByKindAndStatusAndCreatedAtAfter(QueuedEmail.NOTIFICATION, Status.FAILED, yesterday),
				emails.countByKindNotAndStatusAndCreatedAtAfter(QueuedEmail.NOTIFICATION, Status.SENT, yesterday),
				emails.countByKindNotAndStatusAndCreatedAtAfter(QueuedEmail.NOTIFICATION, Status.FAILED, yesterday));
	}
}
