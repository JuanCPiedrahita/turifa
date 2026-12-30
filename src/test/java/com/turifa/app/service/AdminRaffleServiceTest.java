package com.turifa.app.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import com.turifa.app.dto.RaffleAdminRequest;
import com.turifa.app.dto.RaffleAdminResponse;
import com.turifa.app.enums.RaffleStatus;
import com.turifa.app.exception.BadRequestException;
import com.turifa.app.exception.NotFoundException;
import com.turifa.app.exception.ReservationConflictException;
import com.turifa.app.model.Raffle;
import com.turifa.app.repository.OrderRepository;
import com.turifa.app.repository.RaffleRepository;
import com.turifa.app.repository.TicketRepository;
import com.turifa.app.repository.UserRepository;

class AdminRaffleServiceTest {

	private final RaffleRepository raffleRepository = mock(RaffleRepository.class);
	private final TicketRepository ticketRepository = mock(TicketRepository.class);
	private final OrderRepository orderRepository = mock(OrderRepository.class);
	private final UserRepository userRepository = mock(UserRepository.class);
	private final AdminRaffleService service = new AdminRaffleService(
			raffleRepository, ticketRepository, orderRepository, userRepository);

	@Test
	void createsRaffleAndItsAvailableTickets() {
		when(raffleRepository.saveAndFlush(org.mockito.ArgumentMatchers.any(Raffle.class)))
				.thenAnswer(invocation -> {
					Raffle raffle = invocation.getArgument(0);
					raffle.setId(42L);
					return raffle;
				});
		when(ticketRepository.createAvailableTickets(42L, 10, 12)).thenReturn(3);

		RaffleAdminResponse created = service.createRaffle(request(10, 12, RaffleStatus.DRAFT), 7L);

		assertEquals(42L, created.id());
		assertEquals(7L, created.createdBy());
		assertEquals(RaffleStatus.DRAFT, created.status());
		assertEquals(1, created.minimumTicketsPerOrder());
		verify(ticketRepository).createAvailableTickets(42L, 10, 12);
	}

	@Test
	void createsRaffleWithConfiguredMinimumTicketsPerOrder() {
		when(raffleRepository.saveAndFlush(org.mockito.ArgumentMatchers.any(Raffle.class)))
				.thenAnswer(invocation -> {
					Raffle raffle = invocation.getArgument(0);
					raffle.setId(42L);
					return raffle;
				});
		when(ticketRepository.createAvailableTickets(42L, 10, 12)).thenReturn(3);

		RaffleAdminResponse created = service.createRaffle(
				request(10, 12, RaffleStatus.DRAFT, 2), 7L);

		assertEquals(2, created.minimumTicketsPerOrder());
	}

	@Test
	void rejectsMinimumTicketsAboveTheOrderMaximum() {
		assertThrows(BadRequestException.class,
				() -> service.createRaffle(request(10, 12, RaffleStatus.DRAFT, 3), 7L));

		verify(raffleRepository, never()).saveAndFlush(org.mockito.ArgumentMatchers.any(Raffle.class));
	}

	@Test
	void ownerCannotUpdateAnotherOwnersRaffle() {
		when(raffleRepository.findByIdAndCreatedByForUpdate(42L, 8L)).thenReturn(Optional.empty());

		assertThrows(NotFoundException.class,
				() -> service.updateOwnedRaffle(42L, 8L, request(10, 12, RaffleStatus.DRAFT)));

		verify(raffleRepository, never()).saveAndFlush(org.mockito.ArgumentMatchers.any(Raffle.class));
		verify(ticketRepository, never()).deleteAllByRaffleId(42L);
	}

	@Test
	void createsOwnedRaffleInDraftAndAssociatesTheOwner() {
		when(raffleRepository.saveAndFlush(org.mockito.ArgumentMatchers.any(Raffle.class)))
				.thenAnswer(invocation -> {
					Raffle raffle = invocation.getArgument(0);
					raffle.setId(42L);
					return raffle;
				});
		when(ticketRepository.createAvailableTickets(42L, 10, 12)).thenReturn(3);

		RaffleAdminResponse created = service.createOwnedRaffle(
				request(10, 12, RaffleStatus.DRAFT), 8L);

		assertEquals(8L, created.createdBy());
		assertEquals(RaffleStatus.DRAFT, created.status());
		verify(ticketRepository).createAvailableTickets(42L, 10, 12);
	}

	@Test
	void ownerCanActivateTheirDraftRaffle() {
		Raffle raffle = new Raffle();
		raffle.setId(42L);
		raffle.setCreatedBy(8L);
		raffle.setStatus(RaffleStatus.DRAFT);
		when(raffleRepository.findByIdAndCreatedByForUpdate(42L, 8L)).thenReturn(Optional.of(raffle));
		when(raffleRepository.saveAndFlush(raffle)).thenReturn(raffle);

		RaffleAdminResponse updated = service.changeOwnedRaffleStatus(42L, 8L, RaffleStatus.ACTIVE);

		assertEquals(RaffleStatus.ACTIVE, updated.status());
		verify(raffleRepository).saveAndFlush(raffle);
	}

	@Test
	void ownerCannotReopenCompletedRaffle() {
		Raffle raffle = new Raffle();
		raffle.setId(42L);
		raffle.setCreatedBy(8L);
		raffle.setStatus(RaffleStatus.COMPLETED);
		when(raffleRepository.findByIdAndCreatedByForUpdate(42L, 8L)).thenReturn(Optional.of(raffle));

		assertThrows(ReservationConflictException.class,
				() -> service.changeOwnedRaffleStatus(42L, 8L, RaffleStatus.ACTIVE));

		verify(raffleRepository, never()).saveAndFlush(org.mockito.ArgumentMatchers.any(Raffle.class));
	}

	@Test
	void createsRaffleWithTheFullSixDigitTicketRange() {
		when(raffleRepository.saveAndFlush(org.mockito.ArgumentMatchers.any(Raffle.class)))
				.thenAnswer(invocation -> {
					Raffle raffle = invocation.getArgument(0);
					raffle.setId(42L);
					return raffle;
				});
		when(ticketRepository.createAvailableTickets(42L, 0, 999_999)).thenReturn(1_000_000);

		RaffleAdminResponse created = service.createRaffle(
				request(0, 999_999, RaffleStatus.DRAFT), 7L);

		assertEquals(0, created.ticketStartNumber());
		assertEquals(999_999, created.ticketEndNumber());
		verify(ticketRepository).createAvailableTickets(42L, 0, 999_999);
	}

	@Test
	void rejectsTicketNumbersAboveSixDigits() {
		assertThrows(BadRequestException.class,
				() -> service.createRaffle(
						request(1_000_000, 1_000_000, RaffleStatus.DRAFT), 7L));

		verify(raffleRepository, never()).saveAndFlush(org.mockito.ArgumentMatchers.any(Raffle.class));
	}

	@Test
	void rejectsNonHttpPrizeImageUrls() {
		assertThrows(BadRequestException.class,
				() -> service.createRaffle(
						request(10, 12, RaffleStatus.DRAFT, "javascript:alert(1)"), 7L));

		verify(raffleRepository, never()).saveAndFlush(org.mockito.ArgumentMatchers.any(Raffle.class));
	}

	@Test
	void changingTicketRangeRequiresDraftWithoutOrderHistory() {
		Raffle raffle = new Raffle();
		raffle.setId(42L);
		raffle.setTicketStartNumber(10);
		raffle.setTicketEndNumber(12);
		raffle.setStatus(RaffleStatus.ACTIVE);
		when(raffleRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(raffle));

		assertThrows(ReservationConflictException.class,
				() -> service.updateRaffle(42L, request(11, 13, RaffleStatus.ACTIVE)));

		verify(orderRepository, never()).existsByRaffle_Id(42L);
		verify(ticketRepository, never()).deleteAllByRaffleId(42L);
	}

	@Test
	void changingDraftTicketRangeReplacesItsInventory() {
		Raffle raffle = new Raffle();
		raffle.setId(42L);
		raffle.setTicketStartNumber(10);
		raffle.setTicketEndNumber(12);
		raffle.setStatus(RaffleStatus.DRAFT);
		when(raffleRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(raffle));
		when(orderRepository.existsByRaffle_Id(42L)).thenReturn(false);
		when(raffleRepository.saveAndFlush(raffle)).thenReturn(raffle);
		when(ticketRepository.createAvailableTickets(42L, 11, 13)).thenReturn(3);

		RaffleAdminResponse updated = service.updateRaffle(
				42L, request(11, 13, RaffleStatus.DRAFT));

		assertEquals(11, updated.ticketStartNumber());
		assertEquals(13, updated.ticketEndNumber());
		verify(ticketRepository).deleteAllByRaffleId(42L);
		verify(ticketRepository).createAvailableTickets(42L, 11, 13);
	}

	@Test
	void deleteCancelsRaffleWithoutDeletingItsHistory() {
		Raffle raffle = new Raffle();
		raffle.setId(42L);
		raffle.setStatus(RaffleStatus.ACTIVE);
		when(raffleRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(raffle));
		when(raffleRepository.saveAndFlush(raffle)).thenReturn(raffle);

		service.cancelRaffle(42L);

		assertEquals(RaffleStatus.CANCELLED, raffle.getStatus());
		verify(ticketRepository, never()).deleteAllByRaffleId(42L);
	}

	@Test
	void completedRaffleCannotBeCancelled() {
		Raffle raffle = new Raffle();
		raffle.setId(42L);
		raffle.setStatus(RaffleStatus.COMPLETED);
		when(raffleRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(raffle));

		assertThrows(ReservationConflictException.class, () -> service.cancelRaffle(42L));

		assertEquals(RaffleStatus.COMPLETED, raffle.getStatus());
		verify(raffleRepository, never()).saveAndFlush(raffle);
	}

	private RaffleAdminRequest request(int start, int end, RaffleStatus status) {
		return request(start, end, status, null, 1);
	}

	private RaffleAdminRequest request(
			int start, int end, RaffleStatus status, String prizeImageUrl) {
		return request(start, end, status, prizeImageUrl, 1);
	}

	private RaffleAdminRequest request(
			int start, int end, RaffleStatus status, int minimumTicketsPerOrder) {
		return request(start, end, status, null, minimumTicketsPerOrder);
	}

	private RaffleAdminRequest request(
			int start, int end, RaffleStatus status, String prizeImageUrl, int minimumTicketsPerOrder) {
		return new RaffleAdminRequest(
				" Sorteo de prueba ",
				"Descripción",
				start,
				end,
				new BigDecimal("25.00"),
				2,
				minimumTicketsPerOrder,
				15,
				new BigDecimal("5.00"),
				"COP",
				null,
				null,
				null,
				status,
				prizeImageUrl,
				null);
	}
}
