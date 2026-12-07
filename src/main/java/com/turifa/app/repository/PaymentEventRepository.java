package com.turifa.app.repository;

import java.time.OffsetDateTime;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.turifa.app.model.PaymentEvent;

public interface PaymentEventRepository extends JpaRepository<PaymentEvent, Long> {
	boolean existsByPaymentProviderAndExternalEventId(String paymentProvider, String externalEventId);

	@Modifying
	@Query(value = """
			insert into turifa.payment_events
				(payment_provider, external_event_id, event_type, event_payload, received_at, processing_status)
			values
				('WOMPI', :externalEventId, :eventType, cast(:eventPayload as jsonb), :receivedAt, 'RECEIVED')
			on conflict (payment_provider, external_event_id) do nothing
			""", nativeQuery = true)
	int insertIfAbsent(
			@Param("externalEventId") String externalEventId,
			@Param("eventType") String eventType,
			@Param("eventPayload") String eventPayload,
			@Param("receivedAt") OffsetDateTime receivedAt);

	Optional<PaymentEvent> findByPaymentProviderAndExternalEventId(
			String paymentProvider,
			String externalEventId);
}
