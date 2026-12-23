package com.turifa.app.service;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.stream.IntStream;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

class PurchaseReceiptPdfServiceTest {

	private final PurchaseReceiptPdfService service = new PurchaseReceiptPdfService();

	@Test
	void receiptPdfContainsPurchaseAndTicketDetails() throws Exception {
		PurchaseReceiptDetails receipt = new PurchaseReceiptDetails(
				"order-abc-123",
				"Sorteo de prueba",
				999,
				"María Compradora",
				"maria@example.com",
				"+573001112233",
				List.of(7, 42, 315),
				new BigDecimal("30000.00"),
				"COP",
				OffsetDateTime.of(2026, 12, 8, 17, 0, 0, 0, ZoneOffset.UTC));

		byte[] pdf = service.create(receipt);

		try (var document = Loader.loadPDF(pdf)) {
			String text = new PDFTextStripper().getText(document);
			assertTrue(text.contains("WINTICKET"));
			assertTrue(text.contains("order-abc-123"));
			assertTrue(text.contains("María Compradora"));
			assertTrue(text.contains("Sorteo de prueba"));
			assertTrue(text.contains("007, 042, 315"));
			assertTrue(text.contains("TOTAL PAGADO"));
		}
	}

	@Test
	void receiptPdfPaginatesLongTicketLists() throws Exception {
		PurchaseReceiptDetails receipt = new PurchaseReceiptDetails(
				"order-long-list",
				"Sorteo de prueba",
				999,
				"María Compradora",
				null,
				"+573001112233",
				IntStream.rangeClosed(0, 999).boxed().toList(),
				new BigDecimal("10000000.00"),
				"COP",
				OffsetDateTime.of(2026, 12, 8, 17, 0, 0, 0, ZoneOffset.UTC));

		byte[] pdf = service.create(receipt);

		try (var document = Loader.loadPDF(pdf)) {
			String text = new PDFTextStripper().getText(document);
			assertTrue(document.getNumberOfPages() > 1);
			assertTrue(text.contains("999"));
		}
	}
}
