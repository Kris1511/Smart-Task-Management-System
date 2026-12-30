package com.taskflow.common.files;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.taskflow.auth.api.UserDirectory;
import com.taskflow.auth.api.UserSummary;
import com.taskflow.common.error.Exceptions.ConflictException;
import com.taskflow.common.error.Exceptions.ForbiddenException;
import com.taskflow.common.error.Exceptions.NotFoundException;
import com.taskflow.common.files.AttachmentDtos.AttachmentResponse;
import com.taskflow.common.files.AttachmentDtos.Download;
import com.taskflow.common.files.AttachmentDtos.Uploader;
import com.taskflow.common.security.CurrentUser;

/**
 * Files on one kind of item (tasks or projects). The rules are the same for both; who may see an item is up to the
 * subclass:
 * <ul>
 * <li><b>list, download, upload</b> — everyone who can see the item; others get 404;</li>
 * <li><b>replace, delete</b> — the person who uploaded the file and the project's managers;</li>
 * <li>nothing changes while the project is archived (409).</li>
 * </ul>
 */
public abstract class AttachmentService<A extends Attachment> {

	private final AttachmentRepository<A> attachments;
	private final FileStore files;
	private final UserDirectory users;
	private final Clock clock;

	/** The item as the caller sees it. */
	public record Item(long id, boolean canManage, boolean archived) {
	}

	protected enum Change {
		ADDED, REPLACED, DELETED
	}

	protected AttachmentService(AttachmentRepository<A> attachments, FileStore files, UserDirectory users, Clock clock) {
		this.attachments = attachments;
		this.files = files;
		this.users = users;
		this.clock = clock;
	}

	/** The item if the caller may see it, otherwise {@link NotFoundException}. */
	protected abstract Item load(long itemId, CurrentUser actor);

	protected abstract A create(long itemId, StoredFile file, long userId, Instant at);

	/** Inside the transaction of the change. The name is null where there is none before or after it. */
	protected abstract void changed(Item item, Change change, String oldName, String newName, CurrentUser actor);

	/** Newest first. */
	@Transactional(readOnly = true)
	public List<AttachmentResponse> list(long itemId, CurrentUser actor) {
		Item item = load(itemId, actor);
		List<A> rows = attachments.findByItemIdAndDeletedAtIsNullOrderByUploadedAtDescIdDesc(itemId);
		Map<Long, UserSummary> people = users.findByIds(rows.stream().map(Attachment::getUploadedByUserId).distinct().toList());
		return rows.stream().map(a -> toResponse(a, item, people, actor)).toList();
	}

	@Transactional
	public AttachmentResponse add(long itemId, MultipartFile upload, CurrentUser actor) {
		Item item = load(itemId, actor);
		requireWritable(item);
		if (attachments.countByItemIdAndDeletedAtIsNull(itemId) >= files.maxPerItem()) {
			throw new ConflictException("There can be at most " + files.maxPerItem() + " files here. Delete one first.");
		}
		A attachment = attachments.saveAndFlush(create(itemId, files.store(upload), actor.id(), now()));
		changed(item, Change.ADDED, null, attachment.getFileName(), actor);
		return toResponse(attachment, item, actor);
	}

	/**
	 * The new file takes the place of the old one, which is deleted once the change is committed. READ_COMMITTED: what is
	 * read after the lock must include what the previous holder saved.
	 */
	@Transactional(isolation = Isolation.READ_COMMITTED)
	public AttachmentResponse replace(long itemId, long attachmentId, MultipartFile upload, CurrentUser actor) {
		Item item = load(itemId, actor);
		A attachment = forChange(attachmentId, item, actor);
		String oldKey = attachment.getStorageKey();
		String oldName = attachment.getFileName();
		attachment.replace(files.store(upload), actor.id(), now());
		attachments.saveAndFlush(attachment);
		files.deleteAfterCommit(oldKey);
		changed(item, Change.REPLACED, oldName, attachment.getFileName(), actor);
		return toResponse(attachment, item, actor);
	}

	/** The content is deleted; that there was a file, and who deleted it, stays in the database. */
	@Transactional(isolation = Isolation.READ_COMMITTED)
	public void delete(long itemId, long attachmentId, CurrentUser actor) {
		Item item = load(itemId, actor);
		A attachment = forChange(attachmentId, item, actor);
		attachment.delete(actor.id(), now());
		files.deleteAfterCommit(attachment.getStorageKey());
		changed(item, Change.DELETED, attachment.getFileName(), null, actor);
	}

	@Transactional(readOnly = true)
	public Download download(long itemId, long attachmentId, CurrentUser actor) {
		load(itemId, actor);
		A attachment = attachments.findByIdAndItemIdAndDeletedAtIsNull(attachmentId, itemId).orElseThrow(AttachmentService::notFound);
		return new Download(attachment.getFileName(), attachment.getFileType(), files.open(attachment.getStorageKey()));
	}

	private A forChange(long attachmentId, Item item, CurrentUser actor) {
		A attachment = attachments.findForChange(attachmentId, item.id()).orElseThrow(AttachmentService::notFound);
		if (!mayChange(attachment, item, actor)) {
			throw new ForbiddenException("Only the person who uploaded a file and the project's managers can do that.");
		}
		requireWritable(item);
		return attachment;
	}

	private static boolean mayChange(Attachment attachment, Item item, CurrentUser actor) {
		return item.canManage() || attachment.getUploadedByUserId() == actor.id();
	}

	private static void requireWritable(Item item) {
		if (item.archived()) {
			throw new ConflictException("This project is archived. Restore it before making changes.");
		}
	}

	private AttachmentResponse toResponse(A attachment, Item item, CurrentUser actor) {
		return toResponse(attachment, item, users.findByIds(List.of(attachment.getUploadedByUserId())), actor);
	}

	private static AttachmentResponse toResponse(Attachment a, Item item, Map<Long, UserSummary> people, CurrentUser actor) {
		UserSummary uploader = people.get(a.getUploadedByUserId());
		return new AttachmentResponse(a.getId(), a.getFileName(), a.getFileType(), a.getSize(),
				new Uploader(a.getUploadedByUserId(), uploader == null ? "Unknown user" : uploader.fullName()), a.getUploadedAt(),
				!item.archived() && mayChange(a, item, actor));
	}

	private Instant now() {
		return Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
	}

	private static NotFoundException notFound() {
		return new NotFoundException("The file was not found. It may have been deleted.");
	}
}
