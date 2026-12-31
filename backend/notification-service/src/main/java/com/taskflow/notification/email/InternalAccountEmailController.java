package com.taskflow.notification.email;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.taskflow.notification.api.AccountEmail;
import com.taskflow.notification.api.HttpAccountEmails;

import jakarta.validation.Valid;

/** Emails about accounts, for the auth service. Guarded like every internal endpoint, see {@code InternalEventController}. */
@RestController
@PreAuthorize("hasRole('SERVICE')")
public class InternalAccountEmailController {

	private final AccountEmailService emails;

	public InternalAccountEmailController(AccountEmailService emails) {
		this.emails = emails;
	}

	/** 204 if emails can be sent, otherwise 409. */
	@GetMapping(HttpAccountEmails.PATH)
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void available() {
		emails.requireAvailable();
	}

	@PostMapping(HttpAccountEmails.PATH)
	@ResponseStatus(HttpStatus.ACCEPTED)
	public void send(@Valid @RequestBody AccountEmail email) {
		emails.send(email);
	}
}
