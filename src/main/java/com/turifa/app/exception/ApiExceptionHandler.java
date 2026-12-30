package com.turifa.app.exception;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class ApiExceptionHandler {

	@ExceptionHandler(NotFoundException.class)
	ResponseEntity<ProblemDetail> handleNotFound(NotFoundException exception) {
		return problem(HttpStatus.NOT_FOUND, exception.getMessage());
	}

	@ExceptionHandler(ReservationConflictException.class)
	ResponseEntity<ProblemDetail> handleConflict(ReservationConflictException exception) {
		return problem(HttpStatus.CONFLICT, exception.getMessage());
	}

	@ExceptionHandler(WebhookSignatureException.class)
	ResponseEntity<ProblemDetail> handleInvalidWebhookSignature(WebhookSignatureException exception) {
		return problem(HttpStatus.UNAUTHORIZED, exception.getMessage());
	}

	@ExceptionHandler(BadRequestException.class)
	ResponseEntity<ProblemDetail> handleBadRequest(BadRequestException exception) {
		return problem(HttpStatus.BAD_REQUEST, exception.getMessage());
	}

	@ExceptionHandler(PasswordResetDeliveryException.class)
	ResponseEntity<ProblemDetail> handlePasswordResetDelivery(PasswordResetDeliveryException exception) {
		return problem(HttpStatus.SERVICE_UNAVAILABLE,
				"No fue posible enviar el correo en este momento. Intenta más tarde.");
	}

	@ExceptionHandler({
			BadCredentialsException.class,
			DisabledException.class,
			LockedException.class
	})
	ResponseEntity<ProblemDetail> handleAuthenticationFailure(RuntimeException exception) {
		return problem(HttpStatus.UNAUTHORIZED, "Correo o contraseña incorrectos.");
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	ResponseEntity<ProblemDetail> handleValidation(MethodArgumentNotValidException exception) {
		String detail = exception.getBindingResult().getFieldErrors().stream()
				.map(error -> error.getField() + ": " + error.getDefaultMessage())
				.distinct()
				.collect(Collectors.joining("; "));
		return problem(HttpStatus.BAD_REQUEST, detail);
	}

	private ResponseEntity<ProblemDetail> problem(HttpStatus status, String detail) {
		ProblemDetail body = ProblemDetail.forStatusAndDetail(status, detail);
		body.setProperty("timestamp", OffsetDateTime.now(ZoneOffset.UTC));
		return ResponseEntity.status(status).body(body);
	}
}
