package com.turifa.app.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

import com.turifa.app.enums.RaffleStatus;
import com.turifa.app.enums.TicketSalesMode;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RaffleAdminRequest(
		@NotBlank @Size(max = 160) String name,
		String description,
		@NotNull @Min(0) Integer ticketStartNumber,
		@NotNull @Min(0) Integer ticketEndNumber,
		@NotNull @DecimalMin("0.01") @Digits(integer = 12, fraction = 2) BigDecimal ticketPrice,
		@NotNull @Min(1) Integer maxTicketsPerOrder,
		@Min(1) Integer minimumTicketsPerOrder,
		@NotNull @Min(1) Integer reservationMinutes,
		@NotNull @DecimalMin("0.00") @DecimalMax("100.00")
		@Digits(integer = 3, fraction = 2) BigDecimal sellerCommissionPercent,
		@NotBlank @Pattern(regexp = "[A-Z]{3}") String currency,
		OffsetDateTime salesStartAt,
		OffsetDateTime salesEndAt,
		OffsetDateTime drawAt,
		@NotNull RaffleStatus status,
		@Size(max = 2048) String prizeImageUrl,
		TicketSalesMode ticketSalesMode) {
}
