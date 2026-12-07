package com.turifa.app.repository;

import java.util.Optional;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.turifa.app.model.Payment;

public interface PaymentRepository extends JpaRepository<Payment, Long> {
	Optional<Payment> findByPaymentProviderAndProviderReference(String paymentProvider, String providerReference);

	Optional<Payment> findFirstByOrder_IdOrderByCreatedAtDesc(Long orderId);

	List<Payment> findAllByOrder_IdInOrderByCreatedAtDesc(List<Long> orderIds);
}
