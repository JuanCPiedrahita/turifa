package com.turifa.app.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.turifa.app.dto.SellerCommissionResponse;
import com.turifa.app.repository.OrderRepository;
import com.turifa.app.repository.OrderRepository.SellerCommissionProjection;

@Service
public class AdminCommissionService {

	private final OrderRepository orderRepository;

	public AdminCommissionService(OrderRepository orderRepository) {
		this.orderRepository = orderRepository;
	}

	@Transactional(readOnly = true)
	public List<SellerCommissionResponse> listPaidSellerCommissions() {
		return orderRepository.findPaidSellerCommissions().stream()
				.map(this::toResponse)
				.toList();
	}

	private SellerCommissionResponse toResponse(SellerCommissionProjection projection) {
		return new SellerCommissionResponse(
				projection.getSellerId(),
				projection.getSellerName(),
				projection.getCurrency().trim(),
				projection.getPaidOrders(),
				projection.getPaidSales(),
				projection.getCommissionAmount());
	}
}
