package com.taskflow.notification.email;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

/**
 * Fills the email templates in {@code resources/mail}: a frame (layout) around sections, a code or a message. In a template,
 * {@code {{name}}} stands for a text, which is escaped in HTML, and {@code {{&name}}} for something that is HTML already.
 */
@Component
class EmailRenderer {

	private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{(&?)(\\w+)}}");

	private static final String ABOUT_WORK = "You get this email because of your work in TaskFlow.";
	private static final String ABOUT_ACCOUNT = "This email is about the security of your TaskFlow account, so it cannot be switched off.";

	private final String appUrl;
	private final Template layout = new Template("layout");
	private final Template section = new Template("section");
	private final Template code = new Template("code");
	private final Template message = new Template("message");

	/** The same part of an email in both forms. */
	private record Part(String html, String text) {
	}

	private record Template(String html, String text) {

		Template(String name) {
			this(read(name + ".html"), read(name + ".txt"));
		}

		Part with(Map<String, String> values) {
			return new Part(fill(html, values, HtmlUtils::htmlEscape), fill(text, values, UnaryOperator.identity()));
		}
	}

	/** @param path the page of the web app the button opens, such as {@code /tasks/12} */
	record Section(String title, String text, String button, String path) {
	}

	EmailRenderer(EmailSettings settings) {
		this.appUrl = settings.appUrl();
	}

	/** About work: people can choose which of these they get. @param note a line after the sections; may be empty */
	Email render(String subject, String greeting, List<Section> sections, String note) {
		String settings = appUrl + "/settings";
		return frame(subject, greeting, sections(sections), note, new Part(
				ABOUT_WORK + "\n<a href=\"" + HtmlUtils.htmlEscape(settings) + "\" style=\"color:#18181b;\">Choose which emails you get</a>",
				ABOUT_WORK + "\nChoose which emails you get: " + settings));
	}

	/** About somebody's account, with a button. */
	Email renderAccount(String subject, String greeting, List<Section> sections, String note) {
		return frame(subject, greeting, sections(sections), note, new Part(ABOUT_ACCOUNT, ABOUT_ACCOUNT));
	}

	/** About somebody's account, with a code to copy. */
	Email renderCode(String subject, String greeting, String text, String codeToEnter, String note) {
		return frame(subject, greeting, List.of(code.with(Map.of("text", text, "code", codeToEnter))), note, new Part(ABOUT_ACCOUNT, ABOUT_ACCOUNT));
	}

	/** About somebody's account, only text. */
	Email renderMessage(String subject, String greeting, String text, String note) {
		return frame(subject, greeting, List.of(message.with(Map.of("text", text))), note, new Part(ABOUT_ACCOUNT, ABOUT_ACCOUNT));
	}

	private Email frame(String subject, String greeting, List<Part> parts, String note, Part footer) {
		Map<String, String> texts = Map.of("subject", subject, "greeting", greeting, "note", note);
		return new Email(subject, fill(layout.html(), with(texts, parts.stream().map(Part::html), footer.html()), HtmlUtils::htmlEscape),
				fill(layout.text(), with(texts, parts.stream().map(Part::text), footer.text()), UnaryOperator.identity()));
	}

	private static Map<String, String> with(Map<String, String> texts, Stream<String> parts, String footer) {
		Map<String, String> all = new HashMap<>(texts);
		all.put("sections", parts.collect(Collectors.joining()));
		all.put("footer", footer);
		return all;
	}

	private List<Part> sections(List<Section> sections) {
		return sections.stream().map(s -> section.with(
				Map.of("title", s.title(), "text", s.text(), "button", s.button(), "url", appUrl + s.path()))).toList();
	}

	private static String fill(String template, Map<String, String> values, UnaryOperator<String> escape) {
		return PLACEHOLDER.matcher(template).replaceAll(match -> {
			String value = values.get(match.group(2));
			if (value == null) {
				throw new IllegalStateException("Unknown placeholder in an email template: " + match.group());
			}
			return Matcher.quoteReplacement(match.group(1).isEmpty() ? escape.apply(value) : value);
		});
	}

	private static String read(String name) {
		try {
			return new ClassPathResource("mail/" + name).getContentAsString(StandardCharsets.UTF_8).replace("\r\n", "\n");
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
