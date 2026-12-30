package com.taskflow.common.error;

import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.data.core.PropertyReferenceException;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import com.taskflow.common.error.ApiErrorResponse.FieldErrorDetail;
import com.taskflow.common.web.CorrelationIdFilter;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;

/**
 * Converts every exception thrown by a controller into {@link ApiErrorResponse}.
 * Unexpected errors are logged with the request ID and returned as a generic 500 —
 * internal details never reach the client.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

	private final Clock clock;

	public GlobalExceptionHandler(Clock clock) {
		this.clock = clock;
	}

	@ExceptionHandler(ApiException.class)
	ResponseEntity<ApiErrorResponse> handleApi(ApiException ex, HttpServletRequest request) {
		ResponseEntity<ApiErrorResponse> response = build(ex.getStatus(), ex.getCode(), ex.getMessage(), request, ex.getFieldErrors());
		return ResponseEntity.status(response.getStatusCode()).headers(ex.getHeaders()).body(response.getBody());
	}

	/** {@code @PreAuthorize} and other method-security denials raised inside controllers. */
	@ExceptionHandler(AccessDeniedException.class)
	ResponseEntity<ApiErrorResponse> handleAccessDenied(AccessDeniedException ex, HttpServletRequest request) {
		return build(HttpStatus.FORBIDDEN, "FORBIDDEN", "You do not have permission to do that.", request, List.of());
	}

	@ExceptionHandler(AuthenticationException.class)
	ResponseEntity<ApiErrorResponse> handleAuthentication(AuthenticationException ex, HttpServletRequest request) {
		return build(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Authentication is required. Please sign in.", request, List.of());
	}

	/** Unknown property in a {@code sort} parameter. */
	@ExceptionHandler(PropertyReferenceException.class)
	ResponseEntity<ApiErrorResponse> handleBadSort(PropertyReferenceException ex, HttpServletRequest request) {
		return build(HttpStatus.BAD_REQUEST, "BAD_REQUEST", "Cannot sort by '" + ex.getPropertyName() + "'.", request, List.of());
	}

	/** {@code @Valid @RequestBody} and {@code @ModelAttribute} binding failures. */
	@ExceptionHandler(BindException.class)
	ResponseEntity<ApiErrorResponse> handleBind(BindException ex, HttpServletRequest request) {
		List<FieldErrorDetail> fields = ex.getBindingResult().getFieldErrors().stream()
				.map(this::toDetail)
				.sorted(Comparator.comparing(FieldErrorDetail::field))
				.toList();
		return validationFailed(fields, request);
	}

	/** Constraint annotations on controller method parameters ({@code @RequestParam @Min(1) int size}). */
	@ExceptionHandler(HandlerMethodValidationException.class)
	ResponseEntity<ApiErrorResponse> handleMethodValidation(HandlerMethodValidationException ex, HttpServletRequest request) {
		List<FieldErrorDetail> fields = ex.getParameterValidationResults().stream()
				.flatMap(result -> result.getResolvableErrors().stream()
						.map(error -> new FieldErrorDetail(result.getMethodParameter().getParameterName(), error.getDefaultMessage())))
				.toList();
		return validationFailed(fields, request);
	}

	@ExceptionHandler(ConstraintViolationException.class)
	ResponseEntity<ApiErrorResponse> handleConstraintViolation(ConstraintViolationException ex, HttpServletRequest request) {
		List<FieldErrorDetail> fields = ex.getConstraintViolations().stream()
				.map(v -> new FieldErrorDetail(lastNode(v.getPropertyPath().toString()), v.getMessage()))
				.sorted(Comparator.comparing(FieldErrorDetail::field))
				.toList();
		return validationFailed(fields, request);
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	ResponseEntity<ApiErrorResponse> handleUnreadable(HttpMessageNotReadableException ex, HttpServletRequest request) {
		return build(HttpStatus.BAD_REQUEST, "MALFORMED_REQUEST", "The request body is missing or is not valid JSON.", request, List.of());
	}

	@ExceptionHandler(MethodArgumentTypeMismatchException.class)
	ResponseEntity<ApiErrorResponse> handleTypeMismatch(MethodArgumentTypeMismatchException ex, HttpServletRequest request) {
		return build(HttpStatus.BAD_REQUEST, "BAD_REQUEST", "Parameter '" + ex.getName() + "' has an invalid value.", request, List.of());
	}

	@ExceptionHandler(MissingServletRequestParameterException.class)
	ResponseEntity<ApiErrorResponse> handleMissingParam(MissingServletRequestParameterException ex, HttpServletRequest request) {
		return build(HttpStatus.BAD_REQUEST, "BAD_REQUEST", "Parameter '" + ex.getParameterName() + "' is required.", request, List.of());
	}

	/** No controller or static resource matches the path. */
	@ExceptionHandler({ NoResourceFoundException.class, NoHandlerFoundException.class })
	ResponseEntity<ApiErrorResponse> handleNoResource(Exception ex, HttpServletRequest request) {
		return build(HttpStatus.NOT_FOUND, "NOT_FOUND", "The requested resource was not found.", request, List.of());
	}

	@ExceptionHandler(HttpRequestMethodNotSupportedException.class)
	ResponseEntity<ApiErrorResponse> handleMethod(HttpRequestMethodNotSupportedException ex, HttpServletRequest request) {
		return build(HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED", "Method " + ex.getMethod() + " is not supported for this resource.", request, List.of());
	}

	@ExceptionHandler(HttpMediaTypeNotSupportedException.class)
	ResponseEntity<ApiErrorResponse> handleMediaType(HttpMediaTypeNotSupportedException ex, HttpServletRequest request) {
		return build(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE", "Content type is not supported. Use application/json.", request, List.of());
	}

	/** Uploads: the limit is taskflow-files-defaults.yml. */
	@ExceptionHandler(MaxUploadSizeExceededException.class)
	ResponseEntity<ApiErrorResponse> handleTooLarge(MaxUploadSizeExceededException ex, HttpServletRequest request) {
		return build(HttpStatus.CONTENT_TOO_LARGE, "FILE_TOO_LARGE", "The file is too large.", request, List.of());
	}

	@ExceptionHandler({ MultipartException.class, MissingServletRequestPartException.class })
	ResponseEntity<ApiErrorResponse> handleMultipart(Exception ex, HttpServletRequest request) {
		return build(HttpStatus.BAD_REQUEST, "BAD_REQUEST", "The upload is not complete. A part named 'file' is required.",
				request, List.of());
	}

	/** Unique/foreign-key/check constraint violations. Constraint names are not exposed. */
	@ExceptionHandler(DataIntegrityViolationException.class)
	ResponseEntity<ApiErrorResponse> handleIntegrity(DataIntegrityViolationException ex, HttpServletRequest request) {
		log.warn("Data integrity violation on {} {}: {}", request.getMethod(), request.getRequestURI(), ex.getMostSpecificCause().getMessage());
		return build(HttpStatus.CONFLICT, "CONFLICT", "This change conflicts with existing data.", request, List.of());
	}

	/** Somebody else saved first, or holds a lock on the same rows for too long. Nothing was saved. */
	@ExceptionHandler(ConcurrencyFailureException.class)
	ResponseEntity<ApiErrorResponse> handleConcurrentChange(ConcurrencyFailureException ex, HttpServletRequest request) {
		return build(HttpStatus.CONFLICT, "CONFLICT", "This item was changed by someone else. Reload and try again.", request, List.of());
	}

	@ExceptionHandler(Exception.class)
	ResponseEntity<ApiErrorResponse> handleUnexpected(Exception ex, HttpServletRequest request) {
		log.error("Unhandled error on {} {}", request.getMethod(), request.getRequestURI(), ex);
		return build(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR",
				"An unexpected error occurred. Please try again later.", request, List.of());
	}

	private ResponseEntity<ApiErrorResponse> validationFailed(List<FieldErrorDetail> fields, HttpServletRequest request) {
		return build(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "One or more fields are invalid.", request, fields);
	}

	private ResponseEntity<ApiErrorResponse> build(HttpStatus status, String code, String message, HttpServletRequest request,
			List<FieldErrorDetail> fields) {
		ApiErrorResponse body = new ApiErrorResponse(Instant.now(clock), status.value(), code, message,
				request.getRequestURI(), CorrelationIdFilter.currentRequestId(request), fields);
		return ResponseEntity.status(status).body(body);
	}

	private FieldErrorDetail toDetail(FieldError error) {
		return new FieldErrorDetail(error.getField(), error.getDefaultMessage());
	}

	private static String lastNode(String propertyPath) {
		int dot = propertyPath.lastIndexOf('.');
		return dot >= 0 ? propertyPath.substring(dot + 1) : propertyPath;
	}
}
