package com.turifa.app.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.turifa.app.dto.BuyerDetailsRequest;
import com.turifa.app.dto.CreateReservationRequest;
import com.turifa.app.dto.ReservationResponse;
import com.turifa.app.enums.RaffleStatus;
import com.turifa.app.enums.OrderStatus;
import com.turifa.app.enums.SalesChannel;
import com.turifa.app.enums.TicketSalesMode;
import com.turifa.app.enums.TicketStatus;
import com.turifa.app.exception.BadRequestException;
import com.turifa.app.exception.ReservationConflictException;
import com.turifa.app.model.Buyer;
import com.turifa.app.model.Order;
import com.turifa.app.model.OrderTicket;
import com.turifa.app.model.Raffle;
import com.turifa.app.model.Ticket;
import com.turifa.app.repository.BuyerRepository;
import com.turifa.app.repository.OrderRepository;
import com.turifa.app.repository.OrderTicketRepository;
import com.turifa.app.repository.RaffleRepository;
import com.turifa.app.repository.TicketRepository;

class TicketReservationServiceTest {

	private static final OffsetDateTime NOW = OffsetDateTime.of(
			2026, 12, 4, 19, 0, 0, 0, ZoneOffset.UTC);

	private final RaffleRepository raffleRepository = mock(RaffleRepository.class);
	private final TicketRepository ticketRepository = mock(TicketRepository.class);
	private final BuyerRepository buyerRepository = mock(BuyerRepository.class);
	private final OrderRepository orderRepository = mock(OrderRepository.class);
	private final OrderTicketRepository orderTicketRepository = mock(OrderTicketRepository.class);
	private final TicketReservationService service = new TicketReservationService(
			raffleRepository,
			ticketRepository,
			buyerRepository,
			orderRepository,
			orderTicketRepository,
			Clock.fixed(NOW.toInstant(), ZoneOffset.UTC));

	private Raffle raffle;

	@BeforeEach
	void setUp() {
		raffle = new Raffle();
		raffle.setId(4L);
		raffle.setStatus(RaffleStatus.ACTIVE);
		raffle.setTicketStartNumber(1);
		raffle.setTicketEndNumber(100);
		raffle.setTicketPrice(new BigDecimal("2500.00"));
		raffle.setMaxTicketsPerOrder(5);
		raffle.setReservationMinutes(15);
		raffle.setCurrency("COP");
		raffle.setSalesStartAt(NOW.minusDays(1));
		raffle.setSalesEndAt(NOW.plusDays(1));
	}

	@Test
	void reservesAvailableTicketsAndCreatesAnOrder() {
		Ticket first = ticket(10L, 7, TicketStatus.AVAILABLE);
		Ticket second = ticket(11L, 8, TicketStatus.AVAILABLE);
		when(raffleRepository.findByIdForUpdate(4L)).thenReturn(Optional.of(raffle));
		when(ticketRepository.lockByRaffleIdAndNumbers(4L, List.of(7, 8)))
				.thenReturn(List.of(first, second));
		when(buyerRepository.save(any(Buyer.class))).thenAnswer(invocation -> invocation.getArgument(0));
		AtomicReference<Order> savedOrder = new AtomicReference<>();
		when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> {
			Order order = invocation.getArgument(0);
			order.setId(20L);
			savedOrder.set(order);
			return order;
		});

		ReservationResponse response = service.reserve(4L, request(List.of(7, 8)));

		assertEquals("RESERVED", response.status());
		assertEquals(new BigDecimal("5000.00"), response.totalAmount());
		assertEquals(List.of(7, 8), response.ticketNumbers());
		assertEquals(NOW.plusMinutes(15), response.expiresAt());
		assertEquals(TicketStatus.RESERVED, first.getStatus());
		assertEquals(TicketStatus.RESERVED, second.getStatus());
		assertEquals(20L, savedOrder.get().getId());
		assertEquals(SalesChannel.DIRECT, savedOrder.get().getSalesChannel());
		assertNull(savedOrder.get().getSellerUserId());
		verify(orderTicketRepository).saveAll(anyList());
	}

	@Test
	void reservesTicketsForTheAuthenticatedSeller() {
		Ticket ticket = ticket(10L, 7, TicketStatus.AVAILABLE);
		when(raffleRepository.findByIdForUpdate(4L)).thenReturn(Optional.of(raffle));
		when(ticketRepository.lockByRaffleIdAndNumbers(4L, List.of(7))).thenReturn(List.of(ticket));
		when(buyerRepository.save(any(Buyer.class))).thenAnswer(invocation -> invocation.getArgument(0));
		when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));

		service.reserveForSeller(4L, request(List.of(7)), 42L);

		org.mockito.ArgumentCaptor<Order> orderCaptor =
				org.mockito.ArgumentCaptor.forClass(Order.class);
		verify(orderRepository).save(orderCaptor.capture());
		assertEquals(SalesChannel.SELLER, orderCaptor.getValue().getSalesChannel());
		assertEquals(42L, orderCaptor.getValue().getSellerUserId());
	}

	@Test
	void rejectsDuplicateTicketNumbersBeforeLockingTickets() {
		when(raffleRepository.findByIdForUpdate(4L)).thenReturn(Optional.of(raffle));

		assertThrows(BadRequestException.class,
				() -> service.reserve(4L, request(List.of(7, 7))));

		verify(ticketRepository, never()).lockByRaffleIdAndNumbers(any(Long.class), anyList());
	}

	@Test
	void rejectsReservationBelowRaffleMinimumBeforeLockingTickets() {
		raffle.setMinimumTicketsPerOrder(2);
		when(raffleRepository.findByIdForUpdate(4L)).thenReturn(Optional.of(raffle));

		assertThrows(BadRequestException.class,
				() -> service.reserve(4L, request(List.of(7))));

		verify(ticketRepository, never()).lockByRaffleIdAndNumbers(any(Long.class), anyList());
	}

	@Test
	void allowsRandomPackageSizesAboveTheManualSelectionLimit() {
		List<Integer> numbers = IntStream.rangeClosed(1, 10).boxed().toList();
		List<Ticket> tickets = numbers.stream()
				.map(number -> ticket(number.longValue(), number, TicketStatus.AVAILABLE))
				.toList();
		when(raffleRepository.findByIdForUpdate(4L)).thenReturn(Optional.of(raffle));
		when(ticketRepository.lockByRaffleIdAndNumbers(4L, numbers)).thenReturn(tickets);
		when(buyerRepository.save(any(Buyer.class))).thenAnswer(invocation -> invocation.getArgument(0));
		when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));

		ReservationResponse response = service.reserve(4L, request(numbers));

		assertEquals(10, response.ticketNumbers().size());
		verify(orderTicketRepository).saveAll(anyList());
	}

	@Test
	void rejectsLooseTicketsWhenRaffleOnlySellsPackages() {
		raffle.setTicketSalesMode(TicketSalesMode.PACKAGES);
		when(raffleRepository.findByIdForUpdate(4L)).thenReturn(Optional.of(raffle));

		assertThrows(BadRequestException.class,
				() -> service.reserve(4L, request(List.of(7, 8))));

		verify(ticketRepository, never()).lockByRaffleIdAndNumbers(any(Long.class), anyList());
	}

	@Test
	void appliesOrderMaximumToPackageSizesWhenRaffleOnlySellsIndividualTickets() {
		raffle.setTicketSalesMode(TicketSalesMode.INDIVIDUAL);
		when(raffleRepository.findByIdForUpdate(4L)).thenReturn(Optional.of(raffle));

		assertThrows(BadRequestException.class,
				() -> service.reserve(4L, request(IntStream.rangeClosed(1, 10).boxed().toList())));

		verify(ticketRepository, never()).lockByRaffleIdAndNumbers(any(Long.class), anyList());
	}

	@Test
	void rejectsTicketsThatAreAlreadyReserved() {
		Ticket available = ticket(10L, 7, TicketStatus.AVAILABLE);
		Ticket reserved = ticket(11L, 8, TicketStatus.RESERVED);
		when(raffleRepository.findByIdForUpdate(4L)).thenReturn(Optional.of(raffle));
		when(ticketRepository.lockByRaffleIdAndNumbers(4L, List.of(7, 8)))
				.thenReturn(List.of(available, reserved));

		assertThrows(ReservationConflictException.class,
				() -> service.reserve(4L, request(List.of(7, 8))));

		assertEquals(TicketStatus.AVAILABLE, available.getStatus());
		verify(orderRepository, never()).save(any(Order.class));
	}

	@Test
	void expiresReservationsAndReleasesTheirTickets() {
		Order expiredOrder = new Order();
		expiredOrder.setId(30L);
		expiredOrder.setStatus(OrderStatus.RESERVED);
		expiredOrder.setReservationExpiresAt(NOW.minusSeconds(1));
		Ticket reservedTicket = ticket(10L, 7, TicketStatus.RESERVED);
		OrderTicket orderTicket = new OrderTicket();
		orderTicket.setOrder(expiredOrder);
		orderTicket.setTicket(reservedTicket);
		orderTicket.setIsCurrent(true);
		when(orderRepository.findExpiredReservationsForUpdate(
				NOW, List.of(OrderStatus.PENDING, OrderStatus.RESERVED)))
				.thenReturn(List.of(expiredOrder));
		when(orderTicketRepository.findCurrentByOrderId(30L)).thenReturn(List.of(orderTicket));

		int expiredCount = service.expireExpiredReservations();

		assertEquals(1, expiredCount);
		assertEquals(OrderStatus.EXPIRED, expiredOrder.getStatus());
		assertEquals(TicketStatus.AVAILABLE, reservedTicket.getStatus());
		assertFalse(orderTicket.isCurrent());
		assertEquals(NOW, orderTicket.getReleasedAt());
	}

	private CreateReservationRequest request(List<Integer> ticketNumbers) {
		return new CreateReservationRequest(
				new BuyerDetailsRequest("Ada Lovelace", "3001234567", "ada@example.com", null, null),
				ticketNumbers);
	}

	private Ticket ticket(Long id, int number, TicketStatus status) {
		Ticket ticket = new Ticket();
		ticket.setId(id);
		ticket.setRaffle(raffle);
		ticket.setTicketNumber(number);
		ticket.setStatus(status);
		return ticket;
	}
}
