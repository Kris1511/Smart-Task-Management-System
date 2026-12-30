package com.taskflow.task.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import com.jayway.jsonpath.JsonPath;
import com.taskflow.common.files.FileProperties;
import com.taskflow.common.security.Role;
import com.taskflow.testsupport.TestUser;

/** The limits of the real web server, which the other tests go around. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class TaskAttachmentUploadTest extends TaskTestSupport {

	private static final int MB = 1024 * 1024;

	private final HttpClient http = HttpClient.newHttpClient();

	@LocalServerPort
	private int port;

	@Autowired
	private FileProperties settings;

	private TestUser pm;
	private long taskId;

	@BeforeEach
	void seed() throws Exception {
		pm = createUser(Role.PROJECT_MANAGER);
		taskId = createTask(pm, createProject(pm, "Uploads"), "Big files", "");
	}

	private HttpRequest.Builder request(String path) {
		return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/tasks/" + taskId + "/attachments" + path))
				.header("Authorization", bearer(pm));
	}

	private HttpResponse<String> upload(String part, String name, byte[] content) throws Exception {
		ByteArrayOutputStream body = new ByteArrayOutputStream();
		body.writeBytes(("--limit\r\nContent-Disposition: form-data; name=\"" + part + "\"; filename=\"" + name
				+ "\"\r\nContent-Type: text/html\r\n\r\n").getBytes(StandardCharsets.UTF_8));
		body.writeBytes(content);
		body.writeBytes("\r\n--limit--\r\n".getBytes(StandardCharsets.UTF_8));
		return http.send(request("").header("Content-Type", "multipart/form-data; boundary=limit")
				.POST(BodyPublishers.ofByteArray(body.toByteArray())).build(), BodyHandlers.ofString());
	}

	private static byte[] pdf(int size) {
		byte[] content = new byte[size];
		byte[] mark = "%PDF-1.7\n".getBytes(StandardCharsets.US_ASCII);
		System.arraycopy(mark, 0, content, 0, mark.length);
		Arrays.fill(content, mark.length, size, (byte) 'x');
		return content;
	}

	@Test
	void aFileOfTheLargestSizeArrivesAndComesBackUnchanged() throws Exception {
		byte[] content = pdf(10 * MB);
		String name = "Übersicht ".repeat(18) + "日本.pdf";
		HttpResponse<String> response = upload("file", name, content);
		assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
		assertThat((String) JsonPath.read(response.body(), "$.fileName")).isEqualTo(name);
		assertThat((Integer) JsonPath.read(response.body(), "$.size")).isEqualTo(10 * MB);

		HttpResponse<byte[]> download = http.send(request("/" + JsonPath.read(response.body(), "$.id") + "/content").build(),
				BodyHandlers.ofByteArray());
		assertThat(download.statusCode()).isEqualTo(200);
		assertThat(Arrays.equals(download.body(), content)).isTrue();
		assertThat(download.headers().firstValue("Content-Type")).hasValue("application/pdf");
		assertThat(download.headers().firstValue("Content-Disposition").orElseThrow()).startsWith("attachment;");
		assertThat(download.headers().firstValue("Cache-Control").orElseThrow()).contains("no-store");
	}

	@Test
	void largerFilesGetAClearAnswerAndLeaveNothingBehind() throws Exception {
		for (int size : new int[] { 10 * MB + 1, 14 * MB }) {
			HttpResponse<String> response = upload("file", "big.pdf", pdf(size));
			assertThat(response.statusCode()).isEqualTo(413);
			assertThat((String) JsonPath.read(response.body(), "$.error")).isEqualTo("FILE_TOO_LARGE");
		}
		try (var arriving = Files.list(settings.directory().resolve("incoming"))) {
			assertThat(arriving).isEmpty();
		}
	}

	@Test
	void uploadsWithoutAFileAreRefused() throws Exception {
		assertThat(upload("other", "a.pdf", pdf(20)).statusCode()).isEqualTo(400);
		assertThat(http.send(request("").header("Content-Type", "multipart/form-data; boundary=limit")
				.POST(BodyPublishers.ofString("no parts here")).build(), BodyHandlers.ofString()).statusCode()).isEqualTo(400);
		assertThat(http.send(request("").header("Content-Type", "application/json")
				.POST(BodyPublishers.ofString("{}")).build(), BodyHandlers.ofString()).statusCode()).isEqualTo(415);
	}
}
