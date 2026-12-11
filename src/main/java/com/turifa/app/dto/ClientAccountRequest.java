package com.turifa.app.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ClientAccountRequest(
		@NotBlank @Size(max = 160) String fullName,
		@NotBlank @Email @Size(max = 254) String email,
		@Size(max = 30) String phone,
		@NotBlank @Size(min = 12, max = 72) String password) {
}
