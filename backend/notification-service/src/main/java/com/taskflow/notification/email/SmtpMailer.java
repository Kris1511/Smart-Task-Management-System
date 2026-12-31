package com.taskflow.notification.email;

import java.nio.charset.StandardCharsets;
import java.util.Properties;

import org.eclipse.angus.mail.smtp.SMTPAddressFailedException;
import org.eclipse.angus.mail.smtp.SMTPSendFailedException;
import org.eclipse.angus.mail.smtp.SMTPSenderFailedException;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

import com.taskflow.notification.email.EmailSettings.Security;
import com.taskflow.notification.email.MailNotSentException.Reason;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;

/** Sends through the mail server in {@link EmailSettings}. */
@Component
class SmtpMailer implements Mailer {

	private final EmailSettings settings;
	private final JavaMailSenderImpl sender = new JavaMailSenderImpl();

	SmtpMailer(EmailSettings settings) {
		this.settings = settings;
		sender.setHost(settings.host());
		sender.setPort(settings.port());
		sender.setDefaultEncoding(StandardCharsets.UTF_8.name());
		if (!settings.username().isEmpty()) {
			sender.setUsername(settings.username());
			sender.setPassword(settings.password());
		}
		Properties smtp = sender.getJavaMailProperties();
		smtp.setProperty("mail.smtp.auth", Boolean.toString(!settings.username().isEmpty()));
		smtp.setProperty("mail.smtp.connectiontimeout", "5000");
		smtp.setProperty("mail.smtp.timeout", "15000");
		smtp.setProperty("mail.smtp.writetimeout", "15000");
		smtp.setProperty("mail.smtp.ssl.checkserveridentity", "true");
		if (settings.security() == Security.TLS) {
			smtp.setProperty("mail.smtp.ssl.enable", "true");
		} else if (settings.security() == Security.STARTTLS) {
			smtp.setProperty("mail.smtp.starttls.enable", "true");
			smtp.setProperty("mail.smtp.starttls.required", "true"); // without it, a password could go out unencrypted
		}
	}

	@Override
	public void send(String address, Email email) throws MailNotSentException {
		try {
			sender.send(message(address, email));
		} catch (MailAuthenticationException e) {
			throw new MailNotSentException(Reason.SERVER_UNAVAILABLE, "The mail server did not accept the user name and password", e);
		} catch (MailSendException e) {
			throw notSent(e);
		} catch (MailException | MessagingException e) {
			throw new MailNotSentException(Reason.FINAL, "The email could not be put together", e);
		}
	}

	private MimeMessage message(String address, Email email) throws MessagingException {
		MimeMessage message = sender.createMimeMessage();
		MimeMessageHelper helper = new MimeMessageHelper(message, MimeMessageHelper.MULTIPART_MODE_RELATED,
				StandardCharsets.UTF_8.name());
		helper.setFrom(settings.from());
		helper.setTo(address);
		helper.setSubject(email.subject());
		helper.setText(email.text(), email.html());
		message.setHeader("Auto-Submitted", "auto-generated"); // no out-of-office replies, please
		return message;
	}

	private static MailNotSentException notSent(MailSendException e) {
		if (e.getCause() != null) { // before anything was sent
			return new MailNotSentException(Reason.SERVER_UNAVAILABLE, "The mail server could not be reached", e);
		}
		Throwable failure = e.getFailedMessages().values().stream().findFirst().orElse(null);
		int answer = answer(failure);
		if (answer >= 400 && answer < 500) {
			return new MailNotSentException(Reason.TRY_LATER, "The mail server asked to try again later (" + answer + ")", e);
		}
		if (answer >= 500) {
			return new MailNotSentException(Reason.FINAL, "The mail server refused the email (" + answer + ")", e);
		}
		return new MailNotSentException(Reason.FINAL, "The mail server stopped answering; the email may have arrived", e);
	}

	/** The number the server answered with, such as 550; -1 if there was none. */
	private static int answer(Throwable failure) {
		int answer = -1;
		// The outermost is a summary; the one about the address or the message is further inside.
		for (Throwable t = failure; t != null; t = t instanceof MessagingException m ? m.getNextException() : t.getCause()) {
			if (t instanceof SMTPAddressFailedException a) {
				answer = a.getReturnCode();
			} else if (t instanceof SMTPSenderFailedException s) {
				answer = s.getReturnCode();
			} else if (t instanceof SMTPSendFailedException s) {
				answer = s.getReturnCode();
			}
		}
		return answer;
	}
}
