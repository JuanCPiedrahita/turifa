package com.turifa.app.dto;

public record ClientAccountResponse(
		Long id,
		String fullName,
		String email,
		String phone,
		String status) {
}
