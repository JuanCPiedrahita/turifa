package com.turifa.app.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

public record ReservationResponse(
		String orderCode,
		String status,
		List<Integer> ticketNumbers,
		BigDecimal totalAmount,
		String currency,
		OffsetDateTime expiresAt) {
}
