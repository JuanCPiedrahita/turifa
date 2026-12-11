package com.turifa.app.controller;

import java.nio.file.Path;

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import com.turifa.app.service.RaffleImageStorage;

@RestController
public class RaffleImageController {

	private final RaffleImageStorage imageStorage;

	public RaffleImageController(RaffleImageStorage imageStorage) {
		this.imageStorage = imageStorage;
	}

	@GetMapping("/raffle-images/{filename:.+}")
	public ResponseEntity<Resource> getImage(@PathVariable String filename) {
		Path imagePath = imageStorage.resolve(filename);
		MediaType contentType = filename.endsWith(".png") ? MediaType.IMAGE_PNG : MediaType.IMAGE_JPEG;
		return ResponseEntity.ok()
				.contentType(contentType)
				.body(new FileSystemResource(imagePath));
	}
}
