package com.turifa.app.dto;

import java.util.List;

public record AvailableTicketsResponse(
		Long raffleId,
		int page,
		int pageSize,
		long totalElements,
		int totalPages,
		List<Integer> ticketNumbers) {
}
