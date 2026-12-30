package com.turifa.app.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

import com.turifa.app.enums.TicketSalesMode;

public record RaffleResponse(
		Long id,
		String name,
		String description,
		Integer ticketStartNumber,
		Integer ticketEndNumber,
		BigDecimal ticketPrice,
		Integer maxTicketsPerOrder,
		Integer minimumTicketsPerOrder,
		String currency,
		OffsetDateTime salesStartAt,
		OffsetDateTime salesEndAt,
		long availableTickets,
		long soldTickets,
		String ownerFullName,
		String prizeImageUrl,
		TicketSalesMode ticketSalesMode) {
}
