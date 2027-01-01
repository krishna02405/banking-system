package com.krishna.bank.exception;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.time.Instant;
import java.util.Comparator;
import java.util.stream.Collectors;

@RestControllerAdvice
public class GlobalExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

	@ExceptionHandler(ResourceNotFoundException.class)
	public ResponseEntity<ErrorResponse> handleNotFound(
		ResourceNotFoundException ex,
		HttpServletRequest request
	) {
		return buildResponse(HttpStatus.NOT_FOUND, ex.getErrorCode(), ex.getMessage(), request);
	}

	@ExceptionHandler(ConflictException.class)
	public ResponseEntity<ErrorResponse> handleConflict(
		ConflictException ex,
		HttpServletRequest request
	) {
		return buildResponse(HttpStatus.CONFLICT, ex.getErrorCode(), ex.getMessage(), request);
	}

	@ExceptionHandler(BadRequestException.class)
	public ResponseEntity<ErrorResponse> handleBadRequest(
		BadRequestException ex,
		HttpServletRequest request
	) {
		return buildResponse(HttpStatus.BAD_REQUEST, ex.getErrorCode(), ex.getMessage(), request);
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ResponseEntity<ErrorResponse> handleValidation(
		MethodArgumentNotValidException ex,
		HttpServletRequest request
	) {
		String message = ex.getBindingResult().getFieldErrors().stream()
			.sorted(Comparator.comparing(FieldError::getField))
			.map(error -> error.getField() + ": " + error.getDefaultMessage())
			.collect(Collectors.joining("; "));
		if (message.isBlank()) {
			message = "Invalid request payload";
		}
		return buildResponse(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message, request);
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	public ResponseEntity<ErrorResponse> handleUnreadableMessage(
		HttpMessageNotReadableException ex,
		HttpServletRequest request
	) {
		return buildResponse(
			HttpStatus.BAD_REQUEST,
			"INVALID_REQUEST_BODY",
			"Malformed JSON or invalid field value",
			request
		);
	}

	@ExceptionHandler(MethodArgumentTypeMismatchException.class)
	public ResponseEntity<ErrorResponse> handleTypeMismatch(
		MethodArgumentTypeMismatchException ex,
		HttpServletRequest request
	) {
		String message = "Invalid value for parameter '" + ex.getName() + "'";
		return buildResponse(HttpStatus.BAD_REQUEST, "INVALID_PARAMETER", message, request);
	}

	@ExceptionHandler(DataIntegrityViolationException.class)
	public ResponseEntity<ErrorResponse> handleDataIntegrityViolation(
		DataIntegrityViolationException ex,
		HttpServletRequest request
	) {
		// Never expose SQL details or constraint names to API clients.
		return buildResponse(
			HttpStatus.CONFLICT,
			"CONFLICT",
			"Request conflicts with existing data",
			request
		);
	}

	@ExceptionHandler(NoResourceFoundException.class)
	public ResponseEntity<ErrorResponse> handleNoResourceFound(
		NoResourceFoundException ex,
		HttpServletRequest request
	) {
		return buildResponse(HttpStatus.NOT_FOUND, "NOT_FOUND", "Resource not found", request);
	}

	@ExceptionHandler(Exception.class)
	public ResponseEntity<ErrorResponse> handleUnexpected(
		Exception ex,
		HttpServletRequest request
	) {
		log.error("Unhandled error for {} {}", request.getMethod(), request.getRequestURI(), ex);
		return buildResponse(
			HttpStatus.INTERNAL_SERVER_ERROR,
			"INTERNAL_ERROR",
			"An unexpected error occurred",
			request
		);
	}

	private ResponseEntity<ErrorResponse> buildResponse(
		HttpStatus status,
		String errorCode,
		String message,
		HttpServletRequest request
	) {
		ErrorResponse body = new ErrorResponse(
			Instant.now(),
			status.value(),
			errorCode,
			message,
			request.getRequestURI()
		);
		return ResponseEntity.status(status).body(body);
	}
}
