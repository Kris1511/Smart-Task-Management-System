package com.taskflow.common.files;

import java.nio.charset.StandardCharsets;
import java.util.List;

import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.multipart.MultipartFile;

import com.taskflow.common.files.AttachmentDtos.AttachmentResponse;
import com.taskflow.common.files.AttachmentDtos.Download;
import com.taskflow.common.security.CurrentUser;

/** The endpoints for the files of one kind of item. The subclass gives the path, with {@code {itemId}} in it. */
public abstract class AttachmentController {

	private final AttachmentService<?> attachments;

	protected AttachmentController(AttachmentService<?> attachments) {
		this.attachments = attachments;
	}

	@GetMapping
	public List<AttachmentResponse> list(@PathVariable long itemId, CurrentUser actor) {
		return attachments.list(itemId, actor);
	}

	@PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@ResponseStatus(HttpStatus.CREATED)
	public AttachmentResponse add(@PathVariable long itemId, @RequestPart("file") MultipartFile file, CurrentUser actor) {
		return attachments.add(itemId, file, actor);
	}

	@PutMapping(path = "/{attachmentId}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	public AttachmentResponse replace(@PathVariable long itemId, @PathVariable long attachmentId,
			@RequestPart("file") MultipartFile file, CurrentUser actor) {
		return attachments.replace(itemId, attachmentId, file, actor);
	}

	@DeleteMapping("/{attachmentId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@PathVariable long itemId, @PathVariable long attachmentId, CurrentUser actor) {
		attachments.delete(itemId, attachmentId, actor);
	}

	/** Always as a download, never shown inside the site: a file must not be able to act as a page of TaskFlow. */
	@GetMapping("/{attachmentId}/content")
	public ResponseEntity<Resource> download(@PathVariable long itemId, @PathVariable long attachmentId, CurrentUser actor) {
		Download file = attachments.download(itemId, attachmentId, actor);
		return ResponseEntity.ok()
				.contentType(MediaType.parseMediaType(file.type().contentType()))
				.header(HttpHeaders.CONTENT_DISPOSITION,
						ContentDisposition.attachment().filename(file.fileName(), StandardCharsets.UTF_8).build().toString())
				.header("X-Content-Type-Options", "nosniff")
				.header("Content-Security-Policy", "default-src 'none'; sandbox")
				.body(file.content());
	}
}
