package com.taskflow.notification.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.taskflow.common.error.Exceptions.BadRequestException;
import com.taskflow.common.security.CurrentUser;
import com.taskflow.notification.dto.NotificationDtos.Preference;
import com.taskflow.notification.dto.NotificationDtos.PreferenceChange;
import com.taskflow.notification.email.EmailSettings;
import com.taskflow.notification.entity.NotificationMute;
import com.taskflow.notification.entity.NotificationType;
import com.taskflow.notification.repository.NotificationMuteRepository;

/** Which notification types each user receives, and which also by email. Everything is on until the user switches it off. */
@Service
public class NotificationPreferenceService {

	private final NotificationMuteRepository mutes;
	private final EmailSettings emails;
	private final Clock clock;

	public NotificationPreferenceService(NotificationMuteRepository mutes, EmailSettings emails, Clock clock) {
		this.mutes = mutes;
		this.emails = emails;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public List<Preference> preferences(CurrentUser actor) {
		Map<NotificationType, NotificationMute> muted = mutesOf(actor);
		return Arrays.stream(NotificationType.values()).map(type -> {
			NotificationMute mute = muted.get(type);
			boolean enabled = mute == null || !mute.isInAppOff();
			Boolean email = emails.enabled() && type.isEmailed() ? mute == null || !mute.isEmailOff() : null;
			return new Preference(type, enabled, type.isOptional(), email);
		}).toList();
	}

	@Transactional
	public List<Preference> update(List<PreferenceChange> changes, CurrentUser actor) {
		for (PreferenceChange change : changes) {
			if (!change.type().isOptional() && !change.enabled()) {
				throw new BadRequestException("Notifications about assignments and project membership cannot be switched off.");
			}
			if (!change.type().isEmailed() && change.email() != null) {
				throw new BadRequestException("There are no emails for notifications of type " + change.type() + ".");
			}
		}
		Map<NotificationType, NotificationMute> muted = mutesOf(actor);
		// The last one wins if a type is in the list twice.
		Map<NotificationType, PreferenceChange> byType = changes.stream()
				.collect(Collectors.toMap(PreferenceChange::type, Function.identity(), (first, last) -> last));
		byType.forEach((type, change) -> {
			NotificationMute mute = muted.get(type);
			boolean inAppOff = !change.enabled();
			boolean emailOff = change.email() != null ? !change.email() : mute != null && mute.isEmailOff();
			if (mute == null && (inAppOff || emailOff)) {
				mutes.save(new NotificationMute(actor.id(), type, inAppOff, emailOff, Instant.now(clock)));
			}
			else if (mute != null && !inAppOff && !emailOff) {
				mutes.delete(mute);
			}
			else if (mute != null) {
				mute.change(inAppOff, emailOff);
			}
		});
		mutes.flush();
		return preferences(actor);
	}

	private Map<NotificationType, NotificationMute> mutesOf(CurrentUser user) {
		return mutes.findByUserId(user.id()).stream().collect(Collectors.toMap(NotificationMute::getType, Function.identity()));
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
