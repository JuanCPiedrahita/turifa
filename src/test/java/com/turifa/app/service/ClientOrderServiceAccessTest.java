package com.turifa.app.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import com.turifa.app.repository.OrderRepository;
import com.turifa.app.repository.OrderTicketRepository;
import com.turifa.app.repository.PaymentRepository;

class ClientOrderServiceAccessTest {

	private final OrderRepository orderRepository = mock(OrderRepository.class);
	private final AdminOrderService service = new AdminOrderService(
			orderRepository, mock(OrderTicketRepository.class), mock(PaymentRepository.class));

	@Test
	void listsOnlyOrdersBelongingToTheClientRaffles() {
		when(orderRepository.findAllByRaffle_CreatedByOrderByCreatedAtDesc(eq(27L), any(Pageable.class)))
				.thenReturn(Page.empty());

		Page<?> result = service.listOrdersForOwner(27L, null, 0, 25);

		assertEquals(0, result.getTotalElements());
		verify(orderRepository).findAllByRaffle_CreatedByOrderByCreatedAtDesc(eq(27L), any(Pageable.class));
		verify(orderRepository, never()).findAllByOrderByCreatedAtDesc(any(Pageable.class));
	}
}
