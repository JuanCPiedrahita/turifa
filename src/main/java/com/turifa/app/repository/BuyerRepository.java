package com.turifa.app.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.turifa.app.model.Buyer;

public interface BuyerRepository extends JpaRepository<Buyer, Long> {
	Optional<Buyer> findByDocumentTypeAndDocumentNumber(String documentType, String documentNumber);
}
