package com.turifa.app.exception;

public class PasswordResetDeliveryException extends RuntimeException {

	public PasswordResetDeliveryException(String message) {
		super(message);
	}

	public PasswordResetDeliveryException(String message, Throwable cause) {
		super(message, cause);
	}
}
