package com.taskflow.common.files;

import java.nio.file.Path;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.Assert;
import org.springframework.util.unit.DataSize;

/**
 * Uploaded files ({@code taskflow.files.*}).
 *
 * @param directory    where this service keeps its files; no other service may use it
 * @param minFreeSpace uploads are refused when less than this would be left on the disk, which the databases may share
 * @param maxPerItem   files on one task or project
 */
@ConfigurationProperties("taskflow.files")
public record FileProperties(
		Path directory,
		@DefaultValue("500MB") DataSize minFreeSpace,
		@DefaultValue("50") int maxPerItem) {

	public FileProperties {
		Assert.isTrue(directory != null && !directory.toString().isBlank(), "taskflow.files.directory (FILES_DIR) must be set");
		directory = directory.toAbsolutePath().normalize();
	}
}
