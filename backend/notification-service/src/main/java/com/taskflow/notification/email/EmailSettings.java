package com.taskflow.notification.email;

import java.net.URI;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.Assert;

import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;

/**
 * Sending emails ({@code taskflow.mail.*}). Without a host there are no emails, only notifications in the app.
 *
 * @param from        the sender, such as {@code TaskFlow <no-reply@example.com>}
 * @param appUrl      where people open the web app; the links in the emails start with it
 * @param delay       how long an email waits before it is sent, so that several notifications for the same person become one
 * @param giveUpAfter how long an email may wait for the mail server
 */
@ConfigurationProperties("taskflow.mail")
public record EmailSettings(
		@DefaultValue("") String host,
		@DefaultValue("587") int port,
		@DefaultValue("") String username,
		@DefaultValue("") String password,
		@DefaultValue("starttls") Security security,
		@DefaultValue("") String from,
		@DefaultValue("") String appUrl,
		@DefaultValue("30s") Duration delay,
		@DefaultValue("24h") Duration giveUpAfter) {

	public enum Security {
		/** Starts unencrypted and must switch to TLS before anything is sent (usually port 587). */
		STARTTLS,
		/** TLS from the start (usually port 465). */
		TLS,
		/** Only for a test mailbox on the same machine. */
		NONE
	}

	public EmailSettings {
		host = host.strip();
		appUrl = appUrl.strip().replaceAll("/+$", "");
		if (!host.isEmpty()) {
			Assert.isTrue(isAddress(from), "taskflow.mail.from (MAIL_FROM) must be an email address when MAIL_HOST is set");
			Assert.isTrue(isWebAddress(appUrl), "taskflow.mail.app-url (APP_URL) must be the address of the web app, such as "
					+ "https://app.example.com, when MAIL_HOST is set");
			Assert.isTrue(username.isEmpty() == password.isEmpty(),
					"taskflow.mail: MAIL_USERNAME and MAIL_PASSWORD belong together");
			Assert.isTrue(security != Security.NONE || username.isEmpty(),
					"taskflow.mail: a password must not be sent unencrypted; set MAIL_SECURITY to starttls or tls");
		}
	}

	public boolean enabled() {
		return !host.isEmpty();
	}

	private static boolean isAddress(String text) {
		try {
			InternetAddress[] addresses = InternetAddress.parse(text, true);
			return addresses.length == 1 && addresses[0].getAddress().contains("@");
		} catch (AddressException e) {
			return false;
		}
	}

	private static boolean isWebAddress(String text) {
		try {
			URI url = URI.create(text);
			return ("https".equals(url.getScheme()) || "http".equals(url.getScheme())) && url.getHost() != null;
		} catch (IllegalArgumentException e) {
			return false;
		}
	}

	/** Without the password. */
	@Override
	public String toString() {
		return "EmailSettings[host=" + host + ", port=" + port + ", security=" + security + "]";
	}
}
