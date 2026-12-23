package com.turifa.app.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.math.BigInteger;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

class WompiTransactionClientTest {

	@Test
	void queriesSandboxUsingPrivateKeyAndMapsAuthoritativeTransaction() {
		RestClient.Builder builder = RestClient.builder();
		MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
		WompiTransactionClient client = new WompiTransactionClient(builder, "sandbox", "private-test-key");
		server.expect(requestTo("https://sandbox.wompi.co/v1/transactions/transaction-1"))
				.andExpect(method(HttpMethod.GET))
				.andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer private-test-key"))
				.andRespond(withSuccess("""
						{"data":{"id":"transaction-1","reference":"order-1","status":"APPROVED",
						"amount_in_cents":2500,"currency":"COP"}}
						""", MediaType.APPLICATION_JSON));

		WompiTransactionSnapshot transaction = client.getTransaction("transaction-1");

		assertEquals("order-1", transaction.reference());
		assertEquals("APPROVED", transaction.status());
		assertEquals(BigInteger.valueOf(2500), transaction.amountInCents());
		server.verify();
	}

	@Test
	void rejectsRequestsWhenPrivateKeyIsNotConfigured() {
		WompiTransactionClient client = new WompiTransactionClient(
				RestClient.builder(), "sandbox", "");

		assertThrows(ResponseStatusException.class, () -> client.getTransaction("transaction-1"));
	}

	@Test
	void findsLatestTransactionByOrderReference() {
		RestClient.Builder builder = RestClient.builder();
		MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
		WompiTransactionClient client = new WompiTransactionClient(builder, "sandbox", "private-test-key");
		server.expect(requestTo(
				"https://sandbox.wompi.co/v1/transactions?reference=order-1"))
				.andExpect(method(HttpMethod.GET))
				.andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer private-test-key"))
				.andRespond(withSuccess("""
						{"data":[
						{"id":"transaction-old","reference":"order-1","status":"DECLINED",
						"amount_in_cents":2500,"currency":"COP"},
						{"id":"transaction-latest","reference":"order-1","status":"APPROVED",
						"amount_in_cents":2500,"currency":"COP"}]}
						""", MediaType.APPLICATION_JSON));

		Optional<WompiTransactionSnapshot> transaction =
				client.findLatestByReference("order-1");

		assertEquals("transaction-latest", transaction.orElseThrow().id());
		server.verify();
	}
}
