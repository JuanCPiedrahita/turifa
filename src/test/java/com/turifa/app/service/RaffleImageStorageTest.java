package com.turifa.app.service;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.web.MockMultipartFile;

import com.turifa.app.exception.BadRequestException;

class RaffleImageStorageTest {

	@TempDir
	Path imageDirectory;

	@Test
	void storesValidatedJpegAndReturnsItsPublicPath() throws Exception {
		byte[] imageBytes;
		try (InputStream input = new ClassPathResource("static/images/premio-mayor-byd-yuan-plus.jpg")
				.getInputStream()) {
			imageBytes = input.readAllBytes();
		}
		RaffleImageStorage storage = new RaffleImageStorage(imageDirectory.toString());
		MockMultipartFile image = new MockMultipartFile(
				"image", "../../prize.jpg", "image/jpeg", imageBytes);

		String imageUrl = storage.store(image);
		Path storedImage = storage.resolve(imageUrl.substring("/raffle-images/".length()));

		assertTrue(imageUrl.matches("/raffle-images/[0-9a-f-]{36}\\.jpg"));
		assertArrayEquals(imageBytes, Files.readAllBytes(storedImage));
	}

	@Test
	void rejectsUnapprovedImageTypes() {
		RaffleImageStorage storage = new RaffleImageStorage(imageDirectory.toString());
		MockMultipartFile image = new MockMultipartFile(
				"image", "prize.svg", "image/svg+xml", "<svg></svg>".getBytes());

		assertThrows(BadRequestException.class, () -> storage.store(image));
	}
}
