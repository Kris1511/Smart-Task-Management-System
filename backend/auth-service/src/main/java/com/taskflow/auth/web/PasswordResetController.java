package com.taskflow.auth.web;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.taskflow.auth.dto.AuthDtos.ChoosePasswordRequest;
import com.taskflow.auth.dto.AuthDtos.ForgotPasswordRequest;
import com.taskflow.auth.service.PasswordResetService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

/** For people who have forgotten their password. Both work without being signed in. */
@Tag(name = "Signing in and your account")
@RestController
@RequestMapping("/api/auth/password")
public class PasswordResetController {

	private final PasswordResetService service;

	public PasswordResetController(PasswordResetService service) {
		this.service = service;
	}

	@Operation(summary = "Forgotten password: ask for a link",
			description = "Sends an email with a link if an active account has this address. The answer is the same if there is none. "
				+ "409 `EMAIL_NOT_SET_UP` if TaskFlow cannot send emails.")
	@SecurityRequirements
	@ApiResponse(responseCode = "202")
	@PostMapping("/forgot")
	@ResponseStatus(HttpStatus.ACCEPTED)
	public void forgot(@Valid @RequestBody ForgotPasswordRequest request) {
		service.requestLink(request.email());
	}

	@Operation(summary = "Forgotten password: choose a new one",
			description = "Works once per link, for 30 minutes; after that 400 `INVALID_RESET_LINK`. Signs the person out everywhere.")
	@SecurityRequirements
	@ApiResponse(responseCode = "204")
	@PostMapping("/reset")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void reset(@Valid @RequestBody ChoosePasswordRequest request) {
		service.choosePassword(request.token(), request.password());
	}
}
