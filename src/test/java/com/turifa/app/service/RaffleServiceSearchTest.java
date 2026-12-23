package com.turifa.app.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import com.turifa.app.dto.AvailableTicketsResponse;
import com.turifa.app.dto.RaffleResponse;
import com.turifa.app.enums.RaffleStatus;
import com.turifa.app.enums.TicketStatus;
import com.turifa.app.exception.BadRequestException;
import com.turifa.app.exception.ReservationConflictException;
import com.turifa.app.model.Raffle;
import com.turifa.app.model.Ticket;
import com.turifa.app.repository.RaffleRepository;
import com.turifa.app.repository.TicketRepository;
import com.turifa.app.repository.UserRepository;

class RaffleServiceSearchTest {

	private final RaffleRepository raffleRepository = mock(RaffleRepository.class);
	private final TicketRepository ticketRepository = mock(TicketRepository.class);
	private final UserRepository userRepository = mock(UserRepository.class);
	private final Raffle raffle = new Raffle();
	private final RaffleService service = new RaffleService(
			raffleRepository,
			ticketRepository,
			userRepository,
			Clock.fixed(Instant.parse("2026-12-08T17:00:00Z"), ZoneOffset.UTC));

	RaffleServiceSearchTest() {
		raffle.setId(42L);
		raffle.setStatus(RaffleStatus.ACTIVE);
		raffle.setTicketStartNumber(0);
		raffle.setTicketEndNumber(999);
		when(raffleRepository.findCurrentlyOnSaleById(
				42L, RaffleStatus.ACTIVE, OffsetDateTime.parse("2026-12-08T17:00:00Z")))
				.thenReturn(Optional.of(raffle));
	}

	@Test
	void findsPageContainingAvailableTicketNumber() {
		when(ticketRepository.countByRaffle_IdAndStatusAndTicketNumberLessThan(
				42L, TicketStatus.AVAILABLE, 123)).thenReturn(123L);
		Ticket ticket = new Ticket();
		ticket.setTicketNumber(123);
		when(ticketRepository.findAllByRaffle_IdAndStatusOrderByTicketNumber(
				42L, TicketStatus.AVAILABLE, PageRequest.of(2, 50)))
				.thenReturn(new PageImpl<>(List.of(ticket), PageRequest.of(2, 50), 200));

		AvailableTicketsResponse response = service.findAvailableTicketPage(42L, 123, 50);

		assertEquals(2, response.page());
		assertEquals(List.of(123), response.ticketNumbers());
		assertEquals(4, response.totalPages());
	}

	@Test
	void rejectsSearchOutsideRaffleTicketRange() {
		assertThrows(BadRequestException.class,
				() -> service.findAvailableTicketPage(42L, 1_000, 50));
	}

	@Test
	void publicRaffleResponsesCountOnlySoldTicketsAsSales() {
		when(raffleRepository.findCurrentlyOnSale(
				RaffleStatus.ACTIVE, OffsetDateTime.parse("2026-12-08T17:00:00Z")))
				.thenReturn(List.of(raffle));
		when(ticketRepository.countByRaffle_IdAndStatus(42L, TicketStatus.AVAILABLE)).thenReturn(700L);
		when(ticketRepository.countByRaffle_IdAndStatus(42L, TicketStatus.SOLD)).thenReturn(200L);

		RaffleResponse listed = service.listRafflesOnSale().get(0);
		RaffleResponse detail = service.getRaffleOnSale(42L);
		assertEquals(700L, listed.availableTickets());
		assertEquals(200L, listed.soldTickets());
		assertEquals(200L, detail.soldTickets());
	}

	@Test
	void selectsOnlySupportedRandomTicketPackages() {
		raffle.setMaxTicketsPerOrder(50);
		when(ticketRepository.findRandomAvailableTicketNumbers(42L, 20))
				.thenReturn(List.of(4, 27, 81, 12, 50, 6, 9, 11, 13, 15,
						19, 21, 24, 30, 35, 40, 45, 55, 60, 70));

		assertEquals(20, service.findRandomAvailableTicketNumbers(42L, 20).size());
		assertThrows(BadRequestException.class,
				() -> service.findRandomAvailableTicketNumbers(42L, 15));
	}

	@Test
	void rejectsRandomPackagesThatExceedRaffleOrInventoryLimits() {
		raffle.setMaxTicketsPerOrder(20);
		when(ticketRepository.findRandomAvailableTicketNumbers(42L, 50))
				.thenReturn(java.util.stream.IntStream.rangeClosed(1, 50).boxed().toList());
		assertEquals(50, service.findRandomAvailableTicketNumbers(42L, 50).size());

		raffle.setMaxTicketsPerOrder(50);
		when(ticketRepository.findRandomAvailableTicketNumbers(42L, 50))
				.thenReturn(List.of(1, 2, 3));
		assertThrows(ReservationConflictException.class,
				() -> service.findRandomAvailableTicketNumbers(42L, 50));
	}
}
