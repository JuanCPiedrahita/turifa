package com.turifa.app.service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Iterator;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import com.turifa.app.exception.BadRequestException;
import com.turifa.app.exception.NotFoundException;

@Component
public class RaffleImageStorage {

	private static final long MAX_IMAGE_SIZE_BYTES = 5L * 1024 * 1024;
	private static final long MAX_IMAGE_PIXELS = 12_000_000;
	private static final Pattern FILE_NAME_PATTERN = Pattern.compile(
			"[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(jpg|png)");

	private final Path directory;

	public RaffleImageStorage(
			@Value("${app.raffle-images.directory:./data/raffle-images}") String directory) {
		this.directory = Path.of(directory).toAbsolutePath().normalize();
	}

	public String store(MultipartFile uploadedImage) {
		if (uploadedImage == null || uploadedImage.isEmpty()) {
			throw new BadRequestException("Selecciona una imagen para subir.");
		}
		if (uploadedImage.getSize() > MAX_IMAGE_SIZE_BYTES) {
			throw new BadRequestException("La imagen no puede superar los 5 MB.");
		}

		byte[] imageBytes;
		try {
			imageBytes = uploadedImage.getBytes();
		} catch (IOException exception) {
			throw new IllegalStateException("No se pudo leer el archivo de imagen.", exception);
		}

		String extension = validateImage(imageBytes, uploadedImage.getContentType());
		String filename = UUID.randomUUID() + "." + extension;
		Path imagePath = directory.resolve(filename).normalize();
		if (!imagePath.startsWith(directory)) {
			throw new IllegalStateException("La ruta de almacenamiento de la imagen no es válida.");
		}

		try {
			Files.createDirectories(directory);
			Files.write(imagePath, imageBytes, StandardOpenOption.CREATE_NEW);
		} catch (IOException exception) {
			throw new IllegalStateException("No se pudo guardar la imagen del sorteo.", exception);
		}
		return "/raffle-images/" + filename;
	}

	public Path resolve(String filename) {
		if (!FILE_NAME_PATTERN.matcher(filename).matches()) {
			throw new NotFoundException("Imagen no encontrada.");
		}
		Path imagePath = directory.resolve(filename).normalize();
		if (!imagePath.startsWith(directory) || !Files.isRegularFile(imagePath)) {
			throw new NotFoundException("Imagen no encontrada.");
		}
		return imagePath;
	}

	public boolean delete(String imageUrl) {
		String prefix = "/raffle-images/";
		if (imageUrl == null || !imageUrl.startsWith(prefix)) {
			return false;
		}
		Path imagePath = directory.resolve(imageUrl.substring(prefix.length())).normalize();
		if (!imagePath.startsWith(directory)) {
			throw new IllegalStateException("La ruta de almacenamiento de la imagen no es válida.");
		}
		try {
			return Files.deleteIfExists(imagePath);
		} catch (IOException exception) {
			throw new IllegalStateException("No se pudo eliminar la imagen del sorteo.", exception);
		}
	}

	private String validateImage(byte[] imageBytes, String contentType) {
		String expectedFormat = switch (contentType == null
				? ""
				: contentType.toLowerCase(Locale.ROOT)) {
			case "image/jpeg" -> "JPEG";
			case "image/png" -> "PNG";
			default -> throw new BadRequestException("Solo se permiten imágenes JPEG o PNG.");
		};

		try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(imageBytes))) {
			if (input == null) {
				throw new BadRequestException("El archivo seleccionado no es una imagen válida.");
			}
			Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
			if (!readers.hasNext()) {
				throw new BadRequestException("El archivo seleccionado no es una imagen válida.");
			}

			ImageReader reader = readers.next();
			try {
				reader.setInput(input, true, true);
				if (!expectedFormat.equalsIgnoreCase(reader.getFormatName())) {
					throw new BadRequestException("El contenido de la imagen no coincide con su formato.");
				}
				int width = reader.getWidth(0);
				int height = reader.getHeight(0);
				if (width < 1 || height < 1 || (long) width * height > MAX_IMAGE_PIXELS) {
					throw new BadRequestException("La imagen supera las dimensiones permitidas.");
				}
			} finally {
				reader.dispose();
			}
		} catch (IOException exception) {
			throw new BadRequestException("El archivo seleccionado no es una imagen válida.");
		}
		return "JPEG".equals(expectedFormat) ? "jpg" : "png";
	}
}
