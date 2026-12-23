package com.turifa.app.service;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Map;
import java.util.List;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

@Service
public class WompiTransactionClient {

	private final RestClient restClient;
	private final String privateKey;

	@Autowired
	public WompiTransactionClient(
			@Value("${app.payment.wompi.environment:sandbox}") String environment,
			@Value("${app.payment.wompi.private-key:}") String privateKey) {
		this(RestClient.builder(), environment, privateKey);
	}

	WompiTransactionClient(
			RestClient.Builder builder,
			String environment,
			String privateKey) {
		String baseUrl = switch (environment) {
			case "sandbox" -> "https://sandbox.wompi.co";
			case "production" -> "https://production.wompi.co";
			default -> throw new IllegalStateException(
					"app.payment.wompi.environment must be 'sandbox' or 'production'.");
		};
		this.restClient = builder.baseUrl(baseUrl).build();
		this.privateKey = privateKey;
	}

	public WompiTransactionSnapshot getTransaction(String transactionId) {
		if (privateKey == null || privateKey.isBlank()) {
			throw new ResponseStatusException(
					HttpStatus.SERVICE_UNAVAILABLE,
					"La llave privada de Wompi no está configurada.");
		}
		try {
			Map<String, Object> response = restClient.get()
					.uri("/v1/transactions/{transactionId}", transactionId)
					.header(HttpHeaders.AUTHORIZATION, "Bearer " + privateKey)
					.retrieve()
					.body(new ParameterizedTypeReference<>() {
					});
			if (response == null) {
				throw new ResponseStatusException(
						HttpStatus.SERVICE_UNAVAILABLE,
						WompiTransactionClient.class.getSimpleName()
								+ " recibió una respuesta vacía de Wompi.");
			}
			Map<?, ?> data = asMap(response.get("data"));
			String id = requiredString(data, "id");
			String reference = requiredString(data, "reference");
			String status = requiredString(data, "status");
			String currency = requiredString(data, "currency");
			BigInteger amountInCents = requiredAmount(data.get("amount_in_cents"));
			if (amountInCents.signum() <= 0) {
				throw new ResponseStatusException(
						HttpStatus.SERVICE_UNAVAILABLE,
						"Wompi devolvió datos incompletos para la transacción.");
			}
			return new WompiTransactionSnapshot(
					id,
					reference,
					status,
					amountInCents,
					currency);
		} catch (RestClientException exception) {
			throw new ResponseStatusException(
					HttpStatus.SERVICE_UNAVAILABLE,
					"No se pudo verificar la transacción con Wompi.",
					exception);
		}
	}

	public Optional<WompiTransactionSnapshot> findLatestByReference(String reference) {
		if (privateKey == null || privateKey.isBlank()) {
			throw new ResponseStatusException(
					HttpStatus.SERVICE_UNAVAILABLE,
					"La llave privada de Wompi no está configurada.");
		}
		try {
			Map<String, Object> response = restClient.get()
					.uri(uriBuilder -> uriBuilder
							.path("/v1/transactions")
							.queryParam("reference", reference)
							.build())
					.header(HttpHeaders.AUTHORIZATION, "Bearer " + privateKey)
					.retrieve()
					.body(new ParameterizedTypeReference<>() {
					});
			if (response == null || !(response.get("data") instanceof List<?> transactions)) {
				throw new ResponseStatusException(
						HttpStatus.SERVICE_UNAVAILABLE,
						"Wompi devolvió una respuesta de transacciones no válida.");
			}
			return transactions.stream()
					.filter(Map.class::isInstance)
					.map(value -> (Map<?, ?>) value)
					.map(this::parseTransaction)
					.reduce((first, second) -> second);
		} catch (RestClientException exception) {
			throw new ResponseStatusException(
					HttpStatus.SERVICE_UNAVAILABLE,
					"No se pudieron consultar las transacciones con Wompi.",
					exception);
		}
	}

	private WompiTransactionSnapshot parseTransaction(Map<?, ?> data) {
		String id = requiredString(data, "id");
		String reference = requiredString(data, "reference");
		String status = requiredString(data, "status");
		String currency = requiredString(data, "currency");
		BigInteger amountInCents = requiredAmount(data.get("amount_in_cents"));
		return new WompiTransactionSnapshot(id, reference, status, amountInCents, currency);
	}

	private Map<?, ?> asMap(Object value) {
		if (value instanceof Map<?, ?> map) {
			return map;
		}
		throw new ResponseStatusException(
				HttpStatus.SERVICE_UNAVAILABLE,
				"Wompi devolvió una respuesta de transacción con formato no válido.");
	}

	private String requiredString(Map<?, ?> values, String fieldName) {
		Object value = values.get(fieldName);
		if (value instanceof String stringValue && !stringValue.isBlank()) {
			return stringValue;
		}
		throw new ResponseStatusException(
				HttpStatus.SERVICE_UNAVAILABLE,
				"Wompi no informó el campo " + fieldName + " de la transacción.");
	}

	private BigInteger requiredAmount(Object value) {
		if (!(value instanceof Number number)) {
			throw new ResponseStatusException(
					HttpStatus.SERVICE_UNAVAILABLE,
					"Wompi no informó un monto en centavos válido.");
		}
		try {
			return new BigDecimal(number.toString()).toBigIntegerExact();
		} catch (ArithmeticException | NumberFormatException exception) {
			throw new ResponseStatusException(
					HttpStatus.SERVICE_UNAVAILABLE,
					"Wompi no informó un monto entero en centavos válido.",
					exception);
		}
	}
}
