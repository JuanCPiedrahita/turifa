package com.turifa.app.service;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.text.NumberFormat;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Currency;
import java.util.List;
import java.util.Locale;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.springframework.stereotype.Service;

@Service
public class PurchaseReceiptPdfService {

	private static final Color NAVY = new Color(9, 45, 75);
	private static final Color TEAL = new Color(22, 185, 200);
	private static final Color TEXT = new Color(18, 50, 75);
	private static final Color MUTED = new Color(98, 121, 139);
	private static final Color PALE = new Color(245, 250, 252);
	private static final Color YELLOW = new Color(245, 200, 74);
	private static final DateTimeFormatter PAID_AT_FORMAT =
			DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm 'UTC'", Locale.ROOT);

	public byte[] create(PurchaseReceiptDetails receipt) {
		try (PDDocument document = new PDDocument();
				ByteArrayOutputStream output = new ByteArrayOutputStream()) {
			drawReceipt(document, receipt);
			document.save(output);
			return output.toByteArray();
		} catch (IOException exception) {
			throw new IllegalStateException("No fue posible generar el comprobante PDF.", exception);
		}
	}

	private void drawReceipt(PDDocument document, PurchaseReceiptDetails receipt) throws IOException {
		PDFont regular = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
		PDFont bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
		List<String> numbers = receipt.ticketNumbers().stream()
				.map(number -> String.format(Locale.ROOT, "%0" + Math.max(2, String.valueOf(
						Math.abs(receipt.ticketEndNumber())).length()) + "d", number))
				.toList();
		List<String> lines = wrap(String.join(", ", numbers), 82);
		PDPage firstPage = new PDPage(PDRectangle.A4);
		document.addPage(firstPage);
		int firstPageCount;
		float ticketBottom;
		try (PDPageContentStream content = new PDPageContentStream(document, firstPage)) {
			float ticketTop = drawFirstPageHeader(content, receipt, regular, bold);
			int firstPageCapacity = Math.max(0, (int) Math.floor((ticketTop - 244) / 15));
			firstPageCount = Math.min(lines.size(), firstPageCapacity);
			ticketBottom = drawTicketPanel(content, bold, lines.subList(0, firstPageCount), ticketTop, false);
			if (firstPageCount == lines.size()) {
				drawTotal(content, regular, bold, receipt, ticketBottom);
			}
		}
		int nextLine = firstPageCount;
		while (nextLine < lines.size()) {
			PDPage continuationPage = new PDPage(PDRectangle.A4);
			document.addPage(continuationPage);
			int endLine = Math.min(nextLine + 30, lines.size());
			try (PDPageContentStream content = new PDPageContentStream(document, continuationPage)) {
				drawContinuationHeader(content, bold);
				ticketBottom = drawTicketPanel(
						content, bold, lines.subList(nextLine, endLine), 750, true);
				if (endLine == lines.size()) {
					drawTotal(content, regular, bold, receipt, ticketBottom);
				}
			}
			nextLine = endLine;
		}
	}

	private float drawFirstPageHeader(
			PDPageContentStream content,
			PurchaseReceiptDetails receipt,
			PDFont regular,
			PDFont bold) throws IOException {
		PDRectangle page = PDRectangle.A4;
		content.setNonStrokingColor(NAVY);
		content.addRect(0, page.getHeight() - 125, page.getWidth(), 125);
		content.fill();
		drawText(content, bold, 23, 48, 785, "WINTICKET", Color.WHITE);
		drawText(content, regular, 10, 48, 762, "LA SUERTE SE SIENTE CERCA", new Color(201, 220, 236));
		drawText(content, bold, 15, 48, 718, "COMPROBANTE DE COMPRA", TEXT);
		drawText(content, regular, 10, 48, 697, "Pago confirmado", TEAL);
		drawText(content, bold, 10, 390, 718, "ORDEN", MUTED);
		drawText(content, bold, 10, 390, 699, receipt.orderCode(), TEXT);
		drawRule(content, 48, 677, 500);

		drawText(content, bold, 9, 48, 651, "COMPRADOR", MUTED);
		List<String> buyerLines = wrap(receipt.buyerFullName(), 78);
		float y = 631;
		for (String line : buyerLines) {
			drawText(content, regular, 12, 48, y, line, TEXT);
			y -= 16;
		}
		if (receipt.buyerEmail() != null && !receipt.buyerEmail().isBlank()) {
			drawText(content, regular, 9, 48, y, receipt.buyerEmail(), MUTED);
			y -= 18;
		}
		drawText(content, bold, 9, 48, y, "SORTEO", MUTED);
		y -= 20;
		List<String> raffleLines = wrap(receipt.raffleName(), 78);
		for (String line : raffleLines) {
			drawText(content, bold, 13, 48, y, line, TEXT);
			y -= 17;
		}
		drawText(content, regular, 9, 48, y,
				"Fecha de pago: " + PAID_AT_FORMAT.format(receipt.paidAt().withOffsetSameInstant(ZoneOffset.UTC)),
				MUTED);
		return y - 28;
	}

	private float drawTicketPanel(
			PDPageContentStream content,
			PDFont bold,
			List<String> lines,
			float top,
			boolean continuation) throws IOException {
		float ticketHeight = 42 + lines.size() * 15;
		float ticketBottom = top - ticketHeight;
		content.setNonStrokingColor(PALE);
		content.addRect(48, ticketBottom, 500, ticketHeight);
		content.fill();
		drawText(content, bold, 9, 64, top - 18,
				continuation ? "TUS NÚMEROS DE LA SUERTE (CONT.)" : "TUS NÚMEROS DE LA SUERTE", MUTED);
		float y = top - 39;
		for (String line : lines) {
			drawText(content, bold, 10, 64, y, line, TEAL);
			y -= 15;
		}
		return ticketBottom;
	}

	private void drawContinuationHeader(PDPageContentStream content, PDFont bold) throws IOException {
		drawText(content, bold, 15, 48, 790, "COMPROBANTE DE COMPRA - CONTINUACIÓN", TEXT);
	}

	private void drawTotal(
			PDPageContentStream content,
			PDFont regular,
			PDFont bold,
			PurchaseReceiptDetails receipt,
			float ticketBottom) throws IOException {
		float totalBottom = ticketBottom - 82;
		content.setNonStrokingColor(YELLOW);
		content.addRect(48, totalBottom, 500, 66);
		content.fill();
		drawText(content, regular, 9, 64, totalBottom + 44, "TOTAL PAGADO", MUTED);
		drawText(content, bold, 20, 64, totalBottom + 19, formatMoney(receipt.totalAmount(), receipt.currency()), NAVY);
		drawText(content, regular, 9, 48, totalBottom - 20,
				"Conserva este comprobante como constancia de tu compra.", MUTED);
	}

	private void drawText(
			PDPageContentStream content,
			PDFont font,
			float size,
			float x,
			float y,
			String value,
			Color color) throws IOException {
		content.beginText();
		content.setFont(font, size);
		content.setNonStrokingColor(color);
		content.newLineAtOffset(x, y);
		content.showText(value == null ? "" : toPdfText(value.replace('\n', ' ').replace('\r', ' ')));
		content.endText();
	}

	private String toPdfText(String value) {
		StringBuilder result = new StringBuilder(value.length());
		value.codePoints().forEach(codePoint -> result.appendCodePoint(codePoint <= 255 ? codePoint : '?'));
		return result.toString();
	}

	private void drawRule(PDPageContentStream content, float x, float y, float width) throws IOException {
		content.setStrokingColor(new Color(220, 232, 238));
		content.moveTo(x, y);
		content.lineTo(x + width, y);
		content.stroke();
	}

	private String formatMoney(java.math.BigDecimal amount, String currency) {
		NumberFormat formatter = NumberFormat.getCurrencyInstance(Locale.forLanguageTag("es-CO"));
		formatter.setCurrency(Currency.getInstance(currency));
		return formatter.format(amount).replace('\u00a0', ' ');
	}

	private List<String> wrap(String text, int maxLength) {
		List<String> lines = new ArrayList<>();
		StringBuilder line = new StringBuilder();
		for (String word : text.split("\\s+")) {
			if (!line.isEmpty() && line.length() + word.length() + 1 > maxLength) {
				lines.add(line.toString());
				line.setLength(0);
			}
			if (!line.isEmpty()) {
				line.append(' ');
			}
			line.append(word);
		}
		if (!line.isEmpty()) {
			lines.add(line.toString());
		}
		return lines.isEmpty() ? List.of("") : lines;
	}
}
