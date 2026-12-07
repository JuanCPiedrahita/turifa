package com.turifa.app.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record BuyerDetailsRequest(
		@NotBlank @Size(max = 160) String fullName,
		@NotBlank @Size(max = 30) String phone,
		@Email @Size(max = 254) String email,
		@Size(max = 30) String documentType,
		@Size(max = 60) String documentNumber) {
}
