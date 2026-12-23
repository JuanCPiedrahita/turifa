package com.turifa.app.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.turifa.app.dto.AvailableTicketsResponse;
import com.turifa.app.dto.CreateReservationRequest;
import com.turifa.app.dto.RaffleResponse;
import com.turifa.app.dto.ReservationResponse;
import com.turifa.app.security.AuthenticatedUser;
import com.turifa.app.service.RaffleService;
import com.turifa.app.service.TicketReservationService;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/raffles")
public class RaffleController {

	private final RaffleService raffleService;
	private final TicketReservationService ticketReservationService;

	public RaffleController(
			RaffleService raffleService,
			TicketReservationService ticketReservationService) {
		this.raffleService = raffleService;
		this.ticketReservationService = ticketReservationService;
	}

	@GetMapping
	public List<RaffleResponse> listRaffles() {
		return raffleService.listRafflesOnSale();
	}

	@GetMapping("/{raffleId}")
	public RaffleResponse getRaffle(@PathVariable Long raffleId) {
		return raffleService.getRaffleOnSale(raffleId);
	}

	@GetMapping("/{raffleId}/tickets")
	public AvailableTicketsResponse listAvailableTickets(
			@PathVariable Long raffleId,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "50") int size,
			@RequestParam(required = false) Integer ticketNumber) {
		if (ticketNumber != null) {
			return raffleService.findAvailableTicketPage(raffleId, ticketNumber, size);
		}
		return raffleService.listAvailableTickets(raffleId, page, size);
	}

	@GetMapping("/{raffleId}/tickets/random")
	public List<Integer> randomAvailableTickets(
			@PathVariable Long raffleId,
			@RequestParam int count) {
		return raffleService.findRandomAvailableTicketNumbers(raffleId, count);
	}

	@PostMapping("/{raffleId}/reservations")
	public ResponseEntity<ReservationResponse> reserveTickets(
			@PathVariable Long raffleId,
			@Valid @RequestBody CreateReservationRequest request,
			@AuthenticationPrincipal AuthenticatedUser user) {
		if (user != null && user.getRoleCodes().contains("SELLER")) {
			return ResponseEntity.status(HttpStatus.CREATED)
					.body(ticketReservationService.reserveForSeller(raffleId, request, user.getId()));
		}
		return ResponseEntity.status(HttpStatus.CREATED)
				.body(ticketReservationService.reserve(raffleId, request));
	}
}
