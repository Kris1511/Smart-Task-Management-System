package com.taskflow.notification.email;

/** A finished email: the same content as HTML and as plain text. */
record Email(String subject, String html, String text) {
}
