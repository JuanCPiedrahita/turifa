package com.turifa.app.dto;

public record WompiCheckoutResponse(
		String publicKey,
		String currency,
		long amountInCents,
		String reference,
		String integritySignature,
		String expirationTime,
		String redirectUrl,
		String customerEmail,
		String customerFullName) {
}
