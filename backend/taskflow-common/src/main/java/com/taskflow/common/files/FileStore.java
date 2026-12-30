package com.taskflow.common.files;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.text.Normalizer;
import java.util.UUID;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import com.taskflow.common.error.Exceptions.BadRequestException;
import com.taskflow.common.error.Exceptions.InsufficientStorageException;
import com.taskflow.common.error.Exceptions.NotFoundException;

/**
 * Keeps uploaded files in a folder on the disk, under random names, so that nothing a user types becomes part of a
 * path. What belongs to a file (its real name, who may see it) is in MySQL.
 */
public class FileStore {

	private static final Logger log = LoggerFactory.getLogger(FileStore.class);

	/** Uploads arrive here first. On the same disk, so that taking one over is only a new name for it. */
	private static final String INCOMING = "incoming";
	static final int MAX_NAME = 200;

	private static final Pattern KEY = Pattern.compile("[0-9a-f]{2}/[0-9a-f]{32}");
	/** Control characters (line breaks and text direction marks included) and what Windows does not allow in a name. */
	private static final Pattern UNSAFE = Pattern.compile("[\\p{Cntrl}\\p{Cf}<>:\"|?*]");

	private final Path directory;
	private final FileProperties settings;

	public FileStore(FileProperties settings) {
		this.settings = settings;
		this.directory = settings.directory();
		try {
			Files.createDirectories(directory.resolve(INCOMING));
			Files.delete(Files.createTempFile(directory.resolve(INCOMING), "check", null));
		}
		catch (IOException e) {
			throw new IllegalStateException("Cannot write to taskflow.files.directory (FILES_DIR): " + directory, e);
		}
	}

	/** Where the web server puts an upload while it arrives. */
	Path incoming() {
		return directory.resolve(INCOMING);
	}

	public int maxPerItem() {
		return settings.maxPerItem();
	}

	/**
	 * Checks the file and stores it: 400 if it has an ending that is not allowed or is not what the ending says, 507 if
	 * the disk is nearly full. If the current transaction fails, the file is removed again.
	 */
	public StoredFile store(MultipartFile upload) {
		String name = cleanName(upload.getOriginalFilename());
		FileType type = FileType.byName(name)
				.orElseThrow(() -> new BadRequestException("This kind of file is not allowed. Allowed are " + FileType.ALLOWED + "."));
		if (upload.isEmpty()) {
			throw new BadRequestException("The file is empty.");
		}
		String id = UUID.randomUUID().toString().replace("-", "");
		String key = id.substring(0, 2) + "/" + id;
		Path incoming = incoming().resolve(id);
		try {
			if (Files.getFileStore(directory).getUsableSpace() - upload.getSize() < settings.minFreeSpace().toBytes()) {
				log.error("An upload was refused: less than {} would be left on the disk of {}", settings.minFreeSpace(), directory);
				throw new InsufficientStorageException();
			}
			upload.transferTo(incoming.toFile());
			if (!FileInspector.isReally(type, incoming)) {
				throw new BadRequestException("The content of “" + name + "” is not a valid " + type + " file.");
			}
			long size = Files.size(incoming);
			Path target = path(key);
			Files.createDirectories(target.getParent());
			Files.move(incoming, target, StandardCopyOption.ATOMIC_MOVE);
			removeIfRolledBack(key);
			return new StoredFile(key, name, type, size);
		}
		catch (IOException e) {
			throw new UncheckedIOException("Storing a file failed", e);
		}
		finally {
			remove(incoming);
		}
	}

	/** The content; 404 if it is not there, for example after restoring an older backup. */
	public Resource open(String key) {
		Path file = path(key);
		if (!Files.isRegularFile(file)) {
			log.error("The stored file {} is missing", key);
			throw new NotFoundException("The content of this file is missing.");
		}
		return new FileSystemResource(file);
	}

	/** Once the current transaction is committed; until then the file may still be needed. */
	public void deleteAfterCommit(String key) {
		TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
			@Override
			public void afterCommit() {
				remove(path(key));
			}
		});
	}

	private void removeIfRolledBack(String key) {
		TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
			@Override
			public void afterCompletion(int status) {
				if (status == STATUS_ROLLED_BACK) {
					remove(path(key));
				}
			}
		});
	}

	/** Never fails: a file nobody can reach any more is only a waste of space. */
	private static void remove(Path file) {
		try {
			Files.deleteIfExists(file);
		}
		catch (IOException e) {
			log.warn("Could not delete the file {}", file, e);
		}
	}

	private Path path(String key) {
		if (!KEY.matcher(key).matches()) {
			throw new IllegalArgumentException("Not a storage key");
		}
		return directory.resolve(key);
	}

	/** Only the last part of a path, without unusual characters, shortened in front of the ending. */
	static String cleanName(String original) {
		String name = original == null ? "" : Normalizer.normalize(original, Normalizer.Form.NFC);
		name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
		name = UNSAFE.matcher(name).replaceAll("").strip();
		int dot = name.lastIndexOf('.');
		if (dot <= 0 || dot == name.length() - 1) {
			throw new BadRequestException("The file needs a name with an ending. Allowed are " + FileType.ALLOWED + ".");
		}
		if (name.length() > MAX_NAME) {
			String ending = name.substring(dot);
			if (ending.length() > 10) {
				throw new BadRequestException("This kind of file is not allowed. Allowed are " + FileType.ALLOWED + ".");
			}
			int end = MAX_NAME - ending.length();
			if (Character.isHighSurrogate(name.charAt(end - 1))) {
				end--; // never split a surrogate pair (emoji)
			}
			name = name.substring(0, end) + ending;
		}
		return name;
	}
}
