package com.turifa.app.controller;

import java.net.URI;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import com.turifa.app.dto.RaffleAdminRequest;
import com.turifa.app.dto.RaffleAdminResponse;
import com.turifa.app.security.AuthenticatedUser;
import com.turifa.app.service.AdminRaffleService;
import com.turifa.app.service.RaffleImageService;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/admin/raffles")
public class AdminController {

	private final AdminRaffleService adminRaffleService;
	private final RaffleImageService raffleImageService;

	public AdminController(AdminRaffleService adminRaffleService, RaffleImageService raffleImageService) {
		this.adminRaffleService = adminRaffleService;
		this.raffleImageService = raffleImageService;
	}

	@GetMapping
	public List<RaffleAdminResponse> listRaffles(@RequestParam(required = false) Long sellerId) {
		return adminRaffleService.listRaffles(sellerId);
	}

	@GetMapping("/{raffleId}")
	public RaffleAdminResponse getRaffle(@PathVariable Long raffleId) {
		return adminRaffleService.getRaffle(raffleId);
	}

	@PostMapping(value = "/{raffleId}/image", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	public ResponseEntity<Void> uploadRaffleImage(
			@PathVariable Long raffleId,
			@RequestPart("image") MultipartFile image) {
		raffleImageService.uploadForAdmin(raffleId, image);
		return ResponseEntity.noContent().build();
	}

	@DeleteMapping("/{raffleId}/image")
	public ResponseEntity<Void> deleteRaffleImage(@PathVariable Long raffleId) {
		raffleImageService.deleteForAdmin(raffleId);
		return ResponseEntity.noContent().build();
	}

	@PostMapping
	public ResponseEntity<RaffleAdminResponse> createRaffle(
			@Valid @RequestBody RaffleAdminRequest request,
			@AuthenticationPrincipal AuthenticatedUser user) {
		RaffleAdminResponse created = adminRaffleService.createRaffle(request, user.getId());
		URI location = ServletUriComponentsBuilder.fromCurrentRequest()
				.path("/{raffleId}")
				.buildAndExpand(created.id())
				.toUri();
		return ResponseEntity.created(location).body(created);
	}

	@PutMapping("/{raffleId}")
	public RaffleAdminResponse updateRaffle(
			@PathVariable Long raffleId,
			@Valid @RequestBody RaffleAdminRequest request) {
		return adminRaffleService.updateRaffle(raffleId, request);
	}

	@DeleteMapping("/{raffleId}")
	public ResponseEntity<Void> cancelRaffle(@PathVariable Long raffleId) {
		adminRaffleService.cancelRaffle(raffleId);
		return ResponseEntity.status(HttpStatus.NO_CONTENT).build();
	}
}
