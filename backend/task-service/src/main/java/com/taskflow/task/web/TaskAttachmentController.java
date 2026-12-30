package com.taskflow.task.web;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.taskflow.common.files.AttachmentController;
import com.taskflow.task.service.TaskAttachmentService;

/** /api/tasks/{taskId}/attachments */
@RestController
@RequestMapping("/api/tasks/{itemId}/attachments")
public class TaskAttachmentController extends AttachmentController {

	public TaskAttachmentController(TaskAttachmentService attachments) {
		super(attachments);
	}
}
