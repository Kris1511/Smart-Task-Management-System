package com.taskflow.notification.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.taskflow.common.error.Exceptions.BadRequestException;
import com.taskflow.common.security.CurrentUser;
import com.taskflow.notification.dto.NotificationDtos.Preference;
import com.taskflow.notification.dto.NotificationDtos.PreferenceChange;
import com.taskflow.notification.entity.NotificationMute;
import com.taskflow.notification.entity.NotificationType;
import com.taskflow.notification.repository.NotificationMuteRepository;

/** Which notification types each user receives. Everything is on until the user switches it off. */
@Service
public class NotificationPreferenceService {

	private final NotificationMuteRepository mutes;
	private final Clock clock;

	public NotificationPreferenceService(NotificationMuteRepository mutes, Clock clock) {
		this.mutes = mutes;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public List<Preference> preferences(CurrentUser actor) {
		Set<NotificationType> muted = mutes.findByUserId(actor.id()).stream()
				.map(NotificationMute::getType)
				.collect(Collectors.toSet());
		return Arrays.stream(NotificationType.values())
				.map(t -> new Preference(t, !muted.contains(t), t.isOptional()))
				.toList();
	}

	@Transactional
	public List<Preference> update(List<PreferenceChange> changes, CurrentUser actor) {
		for (PreferenceChange change : changes) {
			if (!change.type().isOptional() && !change.enabled()) {
				throw new BadRequestException("Notifications about assignments and project membership cannot be switched off.");
			}
		}
		Instant now = Instant.now(clock);
		for (PreferenceChange change : changes) {
			if (!change.type().isOptional()) {
				continue;
			}
			if (change.enabled()) {
				mutes.unmute(actor.id(), change.type());
			}
			else if (!mutes.existsById(new NotificationMute.Key(actor.id(), change.type()))) {
				mutes.save(new NotificationMute(actor.id(), change.type(), now));
			}
		}
		return preferences(actor);
	}

	/** Those among {@code userIds} who switched {@code type} off. */
	@Transactional(readOnly = true)
	public Set<Long> usersMuting(NotificationType type, Collection<Long> userIds) {
		if (!type.isOptional() || userIds.isEmpty()) {
			return Set.of();
		}
		return mutes.findUsersMuting(type, userIds);
	}
}
