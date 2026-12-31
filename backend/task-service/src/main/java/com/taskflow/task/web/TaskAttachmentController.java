package com.taskflow.task.web;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.taskflow.common.files.AttachmentController;
import com.taskflow.task.service.TaskAttachmentService;

import io.swagger.v3.oas.annotations.tags.Tag;

/** /api/tasks/{taskId}/attachments */
@Tag(name = "Files of tasks")
@RestController
@RequestMapping("/api/tasks/{itemId}/attachments")
public class TaskAttachmentController extends AttachmentController {

	public TaskAttachmentController(TaskAttachmentService attachments) {
		super(attachments);
	}
}
