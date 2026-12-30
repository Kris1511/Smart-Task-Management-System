package com.taskflow.task.service;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.taskflow.auth.api.UserDirectory;
import com.taskflow.auth.api.UserSummary;
import com.taskflow.common.cache.ProjectCache;
import com.taskflow.common.error.Exceptions.ForbiddenException;
import com.taskflow.common.error.Exceptions.NotFoundException;
import com.taskflow.common.security.CurrentUser;
import com.taskflow.project.api.ProjectDirectory;
import com.taskflow.task.api.TaskNotificationEvent.Kind;
import com.taskflow.task.dto.TaskDtos.CommentResponse;
import com.taskflow.task.dto.TaskDtos.CommentVersion;
import com.taskflow.task.dto.TaskDtos.Mention;
import com.taskflow.task.entity.CommentMention;
import com.taskflow.task.entity.TaskComment;
import com.taskflow.task.entity.TaskEventType;
import com.taskflow.task.repository.TaskCommentRepository;
import com.taskflow.task.repository.TaskCommentVersionRepository;
import com.taskflow.task.service.TaskService.Loaded;

/**
 * Comments on tasks (FR-06):
 * <ul>
 * <li><b>read</b>, earlier versions included, and <b>write</b> — anyone who can view the task;</li>
 * <li><b>edit</b> — the author only, so nobody's words are changed by somebody else;</li>
 * <li><b>delete</b> — the author and the project's managers; a deleted text is not shown to anyone any more;</li>
 * <li>nothing can be changed while the project is archived (409).</li>
 * </ul>
 */
@Service
public class TaskCommentService {

	private final TaskService taskService;
	private final TaskCommentRepository comments;
	private final TaskCommentVersionRepository versions;
	private final ProjectDirectory projects;
	private final UserDirectory users;
	private final ProjectCache cache;

	TaskCommentService(TaskService taskService, TaskCommentRepository comments, TaskCommentVersionRepository versions,
			ProjectDirectory projects, UserDirectory users, ProjectCache cache) {
		this.taskService = taskService;
		this.comments = comments;
		this.versions = versions;
		this.projects = projects;
		this.users = users;
		this.cache = cache;
	}

	/** Oldest first, without deleted ones. */
	@Transactional(readOnly = true)
	public List<CommentResponse> list(long taskId, CurrentUser actor) {
		Loaded loaded = taskService.load(taskId, actor);
		List<TaskComment> rows = comments.findByTaskIdAndDeletedAtIsNullOrderByCreatedAtAscIdAsc(taskId);
		Map<Long, UserSummary> people = users.findByIds(rows.stream().map(TaskComment::getAuthorUserId).distinct().toList());
		return rows.stream().map(c -> toResponse(c, loaded, people, actor)).toList();
	}

	@Transactional
	public CommentResponse add(long taskId, String body, CurrentUser actor) {
		Loaded loaded = taskService.load(taskId, actor);
		TaskService.requireWritable(loaded);
		String text = body.trim();
		List<CommentMention> mentions = mentionsIn(text, loaded);
		TaskComment comment = comments.saveAndFlush(new TaskComment(taskId, actor.id(), text, mentions, taskService.now()));
		cache.projectChanged(loaded.task().getProjectId());
		taskService.notifyAboutComment(Kind.COMMENTED, loaded.task(), actor, text, idsOf(mentions));
		return toResponse(comment, loaded, actor);
	}

	/**
	 * Setting the same text again changes nothing. People who are newly mentioned are told. READ_COMMITTED: what is read
	 * after the lock must include what the previous holder saved.
	 */
	@Transactional(isolation = Isolation.READ_COMMITTED)
	public CommentResponse edit(long taskId, long commentId, String body, CurrentUser actor) {
		Loaded loaded = taskService.load(taskId, actor);
		TaskComment comment = lock(taskId, commentId);
		if (comment.getAuthorUserId() != actor.id()) {
			throw new ForbiddenException("Only the author can change a comment.");
		}
		TaskService.requireWritable(loaded);
		String text = body.trim();
		if (text.equals(comment.getBody())) {
			return toResponse(comment, loaded, actor);
		}
		Set<Long> mentionedBefore = Set.copyOf(idsOf(comment.getMentions()));
		List<CommentMention> mentions = mentionsIn(text, loaded);
		versions.save(comment.edit(text, mentions, taskService.now()));
		cache.projectChanged(loaded.task().getProjectId());
		List<Long> added = idsOf(mentions).stream().filter(id -> !mentionedBefore.contains(id)).toList();
		if (!added.isEmpty()) {
			taskService.notifyAboutComment(Kind.MENTIONED, loaded.task(), actor, text, added);
		}
		return toResponse(comment, loaded, actor);
	}

	/** READ_COMMITTED: see {@link #edit}. */
	@Transactional(isolation = Isolation.READ_COMMITTED)
	public void delete(long taskId, long commentId, CurrentUser actor) {
		Loaded loaded = taskService.load(taskId, actor);
		TaskComment comment = lock(taskId, commentId);
		if (comment.getAuthorUserId() != actor.id() && !loaded.project().canManage()) {
			throw new ForbiddenException("Only the author and the project's managers can delete a comment.");
		}
		TaskService.requireWritable(loaded);
		versions.save(comment.delete(actor.id(), taskService.now()));
		taskService.record(loaded.task(), actor, TaskEventType.COMMENT_DELETED, null,
				String.valueOf(comment.getAuthorUserId()), taskService.now());
		cache.projectChanged(loaded.task().getProjectId());
	}

	/** The texts the comment had before the present one, newest first. */
	@Transactional(readOnly = true)
	public List<CommentVersion> earlierVersions(long taskId, long commentId, CurrentUser actor) {
		taskService.load(taskId, actor);
		if (!comments.existsByIdAndTaskIdAndDeletedAtIsNull(commentId, taskId)) {
			throw notFound();
		}
		return versions.findByCommentIdOrderByIdDesc(commentId).stream()
				.map(v -> new CommentVersion(v.getBody(), v.getWrittenAt())).toList();
	}

	/** Locked, so that two changes at the same moment both leave their previous text behind. */
	private TaskComment lock(long taskId, long commentId) {
		return comments.findForChange(commentId, taskId).orElseThrow(TaskCommentService::notFound);
	}

	/** Only active members of the project: nobody else can open the task. */
	private List<CommentMention> mentionsIn(String text, Loaded loaded) {
		if (text.indexOf('@') < 0) {
			return List.of();
		}
		Set<Long> members = projects.memberUserIds(List.of(loaded.project().id()));
		return Mentions.in(text, users.findByIds(members).values().stream().filter(UserSummary::active).toList());
	}

	private static List<Long> idsOf(Collection<CommentMention> mentions) {
		return mentions.stream().map(CommentMention::getUserId).sorted().toList();
	}

	private CommentResponse toResponse(TaskComment comment, Loaded loaded, CurrentUser actor) {
		return toResponse(comment, loaded, users.findByIds(List.of(comment.getAuthorUserId())), actor);
	}

	private static CommentResponse toResponse(TaskComment c, Loaded loaded, Map<Long, UserSummary> people, CurrentUser actor) {
		boolean writable = !loaded.project().archived();
		boolean own = c.getAuthorUserId() == actor.id();
		List<Mention> mentions = c.getMentions().stream().map(m -> new Mention(m.getUserId(), m.getName()))
				.sorted(Comparator.comparingLong(Mention::userId)).collect(Collectors.toList());
		return new CommentResponse(c.getId(), TaskService.person(c.getAuthorUserId(), people), c.getBody(), c.getCreatedAt(),
				c.getEditedAt(), mentions, writable && own, writable && (own || loaded.project().canManage()));
	}

	private static NotFoundException notFound() {
		return new NotFoundException("The comment was not found. It may have been deleted.");
	}
}
