package com.turifa.app.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

@Service
public class WhatsAppReceiptSender {

	private final RestClient restClient;
	private final String phoneNumberId;
	private final String accessToken;
	private final String graphApiVersion;
	private final String templateName;
	private final String templateLanguage;

	public WhatsAppReceiptSender(
			@Value("${app.whatsapp.phone-number-id:}") String phoneNumberId,
			@Value("${app.whatsapp.access-token:}") String accessToken,
			@Value("${app.whatsapp.graph-api-version:v22.0}") String graphApiVersion,
			@Value("${app.whatsapp.receipt-template:turifa_purchase_receipt}") String templateName,
			@Value("${app.whatsapp.template-language:es_CO}") String templateLanguage) {
		this.restClient = RestClient.builder().build();
		this.phoneNumberId = phoneNumberId;
		this.accessToken = accessToken;
		this.graphApiVersion = graphApiVersion;
		this.templateName = templateName;
		this.templateLanguage = templateLanguage;
	}

	public void send(PurchaseReceiptDetails receipt, byte[] pdf) {
		validateConfiguration();
		String baseUrl = "https://graph.facebook.com/" + graphApiVersion + "/" + phoneNumberId;
		String mediaId = uploadPdf(baseUrl, receipt, pdf);
		sendTemplate(baseUrl, normalizeRecipient(receipt.buyerPhone()), receipt, mediaId);
	}

	private String uploadPdf(String baseUrl, PurchaseReceiptDetails receipt, byte[] pdf) {
		ByteArrayResource file = new ByteArrayResource(pdf) {
			@Override
			public String getFilename() {
				return "comprobante-" + receipt.orderCode() + ".pdf";
			}
		};
		MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
		form.add("messaging_product", "whatsapp");
		form.add("type", "application/pdf");
		form.add("file", file);

		MediaUploadResponse response = restClient.post()
				.uri(baseUrl + "/media")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
				.contentType(MediaType.MULTIPART_FORM_DATA)
				.body(form)
				.retrieve()
				.body(MediaUploadResponse.class);
		if (response == null || response.id() == null || response.id().isBlank()) {
			throw new IllegalStateException("WhatsApp no devolvió el identificador del comprobante.");
		}
		return response.id();
	}

	private void sendTemplate(
			String baseUrl,
			String recipient,
			PurchaseReceiptDetails receipt,
			String mediaId) {
		String filename = "comprobante-" + receipt.orderCode() + ".pdf";
		Map<String, Object> documentHeader = Map.of(
				"type", "header",
				"parameters", List.of(Map.of(
						"type", "document",
						"document", Map.of("id", mediaId, "filename", filename))));
		List<Map<String, Object>> bodyParameters = new ArrayList<>();
		bodyParameters.add(textParameter(receipt.buyerFullName()));
		bodyParameters.add(textParameter(receipt.raffleName()));
		bodyParameters.add(textParameter(formatTicketNumbers(receipt)));
		bodyParameters.add(textParameter(formatMoney(receipt)));
		bodyParameters.add(textParameter(receipt.orderCode()));
		Map<String, Object> body = Map.of(
				"type", "body",
				"parameters", bodyParameters);
		Map<String, Object> template = Map.of(
				"name", templateName,
				"language", Map.of("code", templateLanguage),
				"components", List.of(documentHeader, body));
		Map<String, Object> request = Map.of(
				"messaging_product", "whatsapp",
				"recipient_type", "individual",
				"to", recipient,
				"type", "template",
				"template", template);

		restClient.post()
				.uri(baseUrl + "/messages")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
				.contentType(MediaType.APPLICATION_JSON)
				.body(request)
				.retrieve()
				.toBodilessEntity();
	}

	private Map<String, Object> textParameter(String value) {
		return Map.of("type", "text", "text", value);
	}

	private String formatTicketNumbers(PurchaseReceiptDetails receipt) {
		int width = Math.max(2, String.valueOf(Math.abs(receipt.ticketEndNumber())).length());
		return receipt.ticketNumbers().stream()
				.map(number -> String.format(Locale.ROOT, "%0" + width + "d", number))
				.collect(Collectors.joining(", "));
	}

	private String formatMoney(PurchaseReceiptDetails receipt) {
		return java.text.NumberFormat.getCurrencyInstance(Locale.forLanguageTag("es-CO"))
				.format(receipt.totalAmount())
				.replace('\u00a0', ' ');
	}

	private String normalizeRecipient(String phone) {
		if (phone == null || phone.isBlank()) {
			throw new IllegalStateException("La compra no tiene un teléfono de destino para WhatsApp.");
		}
		String digits = phone.replaceAll("\\D", "");
		if (phone.trim().startsWith("00") && digits.startsWith("00")) {
			digits = digits.substring(2);
		} else if (!phone.trim().startsWith("+") && digits.length() == 10) {
			digits = "57" + digits;
		}
		if (digits.length() < 8 || digits.length() > 15) {
			throw new IllegalStateException("El teléfono del comprador no tiene un formato internacional válido.");
		}
		return digits;
	}

	private void validateConfiguration() {
		if (phoneNumberId == null || phoneNumberId.isBlank()
				|| accessToken == null || accessToken.isBlank()
				|| !graphApiVersion.matches("v\\d+\\.\\d+")
				|| templateName == null || templateName.isBlank()
				|| templateLanguage == null || templateLanguage.isBlank()) {
			throw new IllegalStateException("La integración de WhatsApp Business no está configurada.");
		}
	}

	private record MediaUploadResponse(String id) {
	}
}
