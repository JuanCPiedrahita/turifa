package com.turifa.app.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record PasswordResetConfirmationRequest(
		@NotBlank @Size(max = 128) String token,
		@NotBlank @Size(min = 12, max = 72) String password) {
}
