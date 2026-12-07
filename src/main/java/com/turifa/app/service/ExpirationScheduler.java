package com.turifa.app.service;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class ExpirationScheduler {

	private final TicketReservationService ticketReservationService;

	public ExpirationScheduler(TicketReservationService ticketReservationService) {
		this.ticketReservationService = ticketReservationService;
	}

	@Scheduled(fixedDelayString = "${app.reservations.expiration-interval-ms:30000}")
	public void expireReservations() {
		ticketReservationService.expireExpiredReservations();
	}
}
