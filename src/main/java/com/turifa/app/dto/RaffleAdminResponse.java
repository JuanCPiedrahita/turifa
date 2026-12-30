package com.turifa.app.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

import com.turifa.app.enums.RaffleStatus;
import com.turifa.app.enums.TicketSalesMode;

public record RaffleAdminResponse(
		Long id,
		String name,
		String description,
		Integer ticketStartNumber,
		Integer ticketEndNumber,
		BigDecimal ticketPrice,
		Integer maxTicketsPerOrder,
		Integer minimumTicketsPerOrder,
		Integer reservationMinutes,
		BigDecimal sellerCommissionPercent,
		String currency,
		OffsetDateTime salesStartAt,
		OffsetDateTime salesEndAt,
		OffsetDateTime drawAt,
		RaffleStatus status,
		Long createdBy,
		OffsetDateTime createdAt,
		OffsetDateTime updatedAt,
		String ownerFullName,
		String ownerEmail,
		String prizeImageUrl,
		TicketSalesMode ticketSalesMode) {
}
