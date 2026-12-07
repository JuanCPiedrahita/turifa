package com.turifa.app.service;

import java.math.BigInteger;

public record WompiTransactionSnapshot(
		String id,
		String reference,
		String status,
		BigInteger amountInCents,
		String currency) {
}
