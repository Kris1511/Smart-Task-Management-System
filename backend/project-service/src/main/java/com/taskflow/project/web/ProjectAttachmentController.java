package com.taskflow.project.web;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.taskflow.common.files.AttachmentController;
import com.taskflow.project.service.ProjectAttachmentService;

import io.swagger.v3.oas.annotations.tags.Tag;

/** /api/projects/{projectId}/attachments */
@Tag(name = "Files of projects")
@RestController
@RequestMapping("/api/projects/{itemId}/attachments")
public class ProjectAttachmentController extends AttachmentController {

	public ProjectAttachmentController(ProjectAttachmentService attachments) {
		super(attachments);
	}
}
