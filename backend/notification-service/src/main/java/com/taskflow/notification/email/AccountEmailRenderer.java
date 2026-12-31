package com.taskflow.notification.email;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

import org.springframework.stereotype.Component;

import com.taskflow.notification.api.AccountEmail;
import com.taskflow.notification.email.EmailRenderer.Section;

/** The texts of the emails about accounts. */
@Component
class AccountEmailRenderer {

	private static final DateTimeFormatter UTC = DateTimeFormatter.ofPattern("d MMMM uuuu 'at' HH:mm 'UTC'", Locale.ENGLISH)
			.withZone(ZoneOffset.UTC);

	private final EmailRenderer renderer;
	private final Clock clock;

	AccountEmailRenderer(EmailRenderer renderer, Clock clock) {
		this.renderer = renderer;
		this.clock = clock;
	}

	Email render(AccountEmail email) {
		String greeting = "Hello " + email.fullName().strip().replaceAll("\\s+", " ") + ",";
		return switch (email.kind()) {
			// The code is not in the subject: that can be read on a locked phone.
			case SIGN_IN_CODE -> renderer.renderCode("Your code to sign in to TaskFlow", greeting,
					"Enter this code to complete your sign-in. " + validity(email), email.secret(),
					"Never pass this code on; nobody from TaskFlow will ask you for it. If you are not signing in right now, somebody "
							+ "else knows your password: please change it.");
			case TWO_FACTOR_CODE -> renderer.renderCode("Your code to turn on two-factor sign-in", greeting,
					"Enter this code to turn on two-factor sign-in. " + validity(email), email.secret(),
					"If you did not ask for this, somebody else is using your account: please change your password.");
			// After the #, so that the token is never sent to a server or written to a log when the link is opened.
			case PASSWORD_RESET -> renderer.renderAccount("Choose a new password for TaskFlow", greeting,
					List.of(new Section("Forgotten your password?", "Choose a new one with this link. It works once. " + validity(email),
							"Choose a new password", "/reset-password#token=" + email.secret())),
					"If you did not ask for this, you need not do anything: your password stays as it is.");
			case PASSWORD_CHANGED -> renderer.renderMessage("Your TaskFlow password was changed", greeting,
					"The password of your account was changed on " + UTC.format(Instant.now(clock))
							+ ". You have been signed out on your other devices.",
					"If it was neither you nor your administrator, please tell your administrator at once.");
			case TWO_FACTOR_OFF -> renderer.renderMessage("Two-factor sign-in was turned off", greeting,
					"Two-factor sign-in was turned off for your account on " + UTC.format(Instant.now(clock))
							+ ". From now on, your password is enough to sign in.",
					"If it was neither you nor your administrator, please change your password and tell your administrator at once.");
		};
	}

	private String validity(AccountEmail email) {
		long minutes = Math.max(1, Math.round(Duration.between(Instant.now(clock), email.validUntil()).toSeconds() / 60.0));
		return "It is valid for " + (minutes == 1 ? "1 minute." : minutes + " minutes.");
	}
}
