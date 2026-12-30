package com.taskflow.common.files;

/**
 * A file that has been checked and stored.
 *
 * @param key  the random name it is stored under
 * @param name the name the person gave it, without a path or unusual characters
 */
public record StoredFile(String key, String name, FileType type, long size) {
}
