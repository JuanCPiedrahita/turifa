package com.turifa.app.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

import com.turifa.app.enums.OrderStatus;

public record AdminOrderResponse(
		Long id,
		String orderCode,
		String raffleName,
		Integer ticketEndNumber,
		String buyerFullName,
		String buyerPhone,
		String buyerEmail,
		List<Integer> ticketNumbers,
		OrderStatus status,
		BigDecimal totalAmount,
		String currency,
		OffsetDateTime createdAt,
		OffsetDateTime reservationExpiresAt,
		OffsetDateTime paidAt,
		String paymentStatus,
		String paymentProvider) {
}
