package com.turifa.app.dto;

import java.time.OffsetDateTime;

public record PaymentStatusResponse(
		String orderStatus,
		String paymentStatus,
		OffsetDateTime reservationExpiresAt) {
}
