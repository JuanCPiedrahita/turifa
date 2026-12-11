package com.turifa.app.dto;

import java.math.BigDecimal;

public record SellerCommissionResponse(
		Long sellerId,
		String sellerName,
		String currency,
		Long paidOrders,
		BigDecimal paidSales,
		BigDecimal commissionAmount) {
}
