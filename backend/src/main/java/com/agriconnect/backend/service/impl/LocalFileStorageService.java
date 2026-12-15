package com.agriconnect.backend.service.impl;

import com.agriconnect.backend.exception.BadRequestException;
import com.agriconnect.backend.exception.ResourceNotFoundException;
import com.agriconnect.backend.service.FileStorageService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class LocalFileStorageService implements FileStorageService {

    private static final long MAX_FILE_SIZE_BYTES = 5L * 1024 * 1024;
    private static final MediaType MEDIA_TYPE_WEBP = MediaType.parseMediaType("image/webp");
    private static final Pattern SAFE_FILENAME = Pattern.compile(
            "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\\.(jpg|png|webp)$");

    private static final Map<String, String> ALLOWED_CONTENT_TYPES = Map.of(
            "image/jpeg", "jpg",
            "image/png", "png",
            "image/webp", "webp"
    );

    private final Path storageRoot;

    public LocalFileStorageService(@Value("${app.storage.product-images-dir}") String storageDir) {
        this.storageRoot = Paths.get(storageDir).toAbsolutePath().normalize();
    }

    @Override
    public String storeProductImage(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BadRequestException("Image file must not be empty");
        }
        if (file.getSize() > MAX_FILE_SIZE_BYTES) {
            throw new BadRequestException("File size exceeds the 5 MB limit");
        }

        String contentType = (file.getContentType() == null)
                ? ""
                : file.getContentType().trim().toLowerCase(Locale.ROOT);
        String expectedExt = ALLOWED_CONTENT_TYPES.get(contentType);
        if (expectedExt == null) {
            throw new BadRequestException("Only JPEG, PNG, and WebP images are allowed");
        }

        String detectedExt = detectExtensionFromMagicBytes(file);
        if (detectedExt == null || !detectedExt.equals(expectedExt)) {
            throw new BadRequestException("File content does not match a valid JPEG, PNG, or WebP image");
        }

        String filename = UUID.randomUUID() + "." + detectedExt;
        try {
            Files.createDirectories(storageRoot);
            Path target = resolveSafePath(filename);
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            }
            return filename;
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to store image file", ex);
        }
    }

    @Override
    public StoredImage loadProductImage(String filename) {
        if (filename == null || !SAFE_FILENAME.matcher(filename).matches()) {
            throw new ResourceNotFoundException("Image not found");
        }

        Path target = resolveSafePath(filename);
        if (!Files.isRegularFile(target) || !Files.isReadable(target)) {
            throw new ResourceNotFoundException("Image not found");
        }

        Resource resource = new FileSystemResource(target);
        return new StoredImage(resource, mediaTypeFor(filename));
    }

    @Override
    public void deleteProductImageByUrl(String imageUrl) {
        if (imageUrl == null) {
            return;
        }
        int lastSlash = imageUrl.lastIndexOf('/');
        String filename = (lastSlash >= 0) ? imageUrl.substring(lastSlash + 1) : imageUrl;
        if (!SAFE_FILENAME.matcher(filename).matches()) {
            return;
        }
        try {
            Files.deleteIfExists(resolveSafePath(filename));
        } catch (IOException ignored) {
            // Avoid failing DB operations if the file was already removed from disk
        }
    }

    private Path resolveSafePath(String filename) {
        Path resolved = storageRoot.resolve(filename).normalize();
        if (!resolved.startsWith(storageRoot)) {
            throw new BadRequestException("Invalid file path");
        }
        return resolved;
    }

    private String detectExtensionFromMagicBytes(MultipartFile file) {
        byte[] header = new byte[12];
        int bytesRead;
        try (InputStream in = file.getInputStream()) {
            bytesRead = in.readNBytes(header, 0, header.length);
        } catch (IOException ex) {
            throw new BadRequestException("Could not read uploaded file");
        }

        if (bytesRead >= 3
                && (header[0] & 0xFF) == 0xFF
                && (header[1] & 0xFF) == 0xD8
                && (header[2] & 0xFF) == 0xFF) {
            return "jpg";
        }
        if (bytesRead >= 8
                && header[0] == (byte) 0x89
                && header[1] == 'P' && header[2] == 'N' && header[3] == 'G'
                && header[4] == 0x0D && header[5] == 0x0A && header[6] == 0x1A && header[7] == 0x0A) {
            return "png";
        }
        if (bytesRead >= 12
                && header[0] == 'R' && header[1] == 'I' && header[2] == 'F' && header[3] == 'F'
                && header[8] == 'W' && header[9] == 'E' && header[10] == 'B' && header[11] == 'P') {
            return "webp";
        }
        return null;
    }

    private MediaType mediaTypeFor(String filename) {
        if (filename.endsWith(".png")) {
            return MediaType.IMAGE_PNG;
        }
        if (filename.endsWith(".webp")) {
            return MEDIA_TYPE_WEBP;
        }
        return MediaType.IMAGE_JPEG;
    }
}
