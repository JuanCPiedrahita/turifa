package com.turifa.app.service;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

public record PurchaseReceiptDetails(
		String orderCode,
		String raffleName,
		Integer ticketEndNumber,
		String buyerFullName,
		String buyerEmail,
		String buyerPhone,
		List<Integer> ticketNumbers,
		BigDecimal totalAmount,
		String currency,
		OffsetDateTime paidAt) {
}
