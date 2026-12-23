package com.turifa.app.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.turifa.app.enums.RaffleStatus;
import com.turifa.app.exception.NotFoundException;
import com.turifa.app.exception.ReservationConflictException;
import com.turifa.app.model.Raffle;
import com.turifa.app.repository.RaffleRepository;

@Service
public class RaffleImageService {

	private final RaffleRepository raffleRepository;
	private final RaffleImageStorage imageStorage;

	public RaffleImageService(RaffleRepository raffleRepository, RaffleImageStorage imageStorage) {
		this.raffleRepository = raffleRepository;
		this.imageStorage = imageStorage;
	}

	@Transactional
	public void uploadForAdmin(Long raffleId, MultipartFile image) {
		upload(raffleRepository.findByIdForUpdate(raffleId)
				.orElseThrow(() -> new NotFoundException("Sorteo no encontrado.")), image);
	}

	@Transactional
	public void uploadForOwner(Long raffleId, Long ownerId, MultipartFile image) {
		Raffle raffle = raffleRepository.findByIdAndCreatedByForUpdate(raffleId, ownerId)
				.orElseThrow(() -> new NotFoundException("Sorteo no encontrado."));
		if (raffle.getStatus() != RaffleStatus.DRAFT) {
			throw new ReservationConflictException("Solo se puede cambiar la imagen de un sorteo en borrador.");
		}
		upload(raffle, image);
	}

	@Transactional
	public void deleteForAdmin(Long raffleId) {
		delete(raffleRepository.findByIdForUpdate(raffleId)
				.orElseThrow(() -> new NotFoundException("Sorteo no encontrado.")));
	}

	@Transactional
	public void deleteForOwner(Long raffleId, Long ownerId) {
		Raffle raffle = raffleRepository.findByIdAndCreatedByForUpdate(raffleId, ownerId)
				.orElseThrow(() -> new NotFoundException("Sorteo no encontrado."));
		if (raffle.getStatus() != RaffleStatus.DRAFT) {
			throw new ReservationConflictException("Solo se puede eliminar la imagen de un sorteo en borrador.");
		}
		delete(raffle);
	}

	private void upload(Raffle raffle, MultipartFile image) {
		raffle.setPrizeImageUrl(imageStorage.store(image));
		raffleRepository.saveAndFlush(raffle);
	}

	private void delete(Raffle raffle) {
		String imageUrl = raffle.getPrizeImageUrl();
		raffle.setPrizeImageUrl(null);
		raffleRepository.saveAndFlush(raffle);
		imageStorage.delete(imageUrl);
	}
}
