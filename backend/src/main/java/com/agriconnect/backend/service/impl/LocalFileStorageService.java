package com.agriconnect.backend.service.impl;

import com.agriconnect.backend.enums.ImageStorageProvider;
import com.agriconnect.backend.exception.BadRequestException;
import com.agriconnect.backend.exception.ResourceNotFoundException;
import com.agriconnect.backend.service.FileStorageService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class LocalFileStorageService implements FileStorageService {

    private static final String LOCAL_URL_PREFIX = "/api/product-images/";
    private static final Pattern SAFE_FILENAME = Pattern.compile(
            "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\\.(jpg|png|webp)$");

    private final Path storageRoot;
    private final ProductImageFileValidator fileValidator;

    public LocalFileStorageService(@Value("${app.storage.product-images-dir}") String storageDir,
                                   ProductImageFileValidator fileValidator) {
        this.storageRoot = Paths.get(storageDir).toAbsolutePath().normalize();
        this.fileValidator = fileValidator;
    }

    @Override
    public StoredProductImage storeProductImage(MultipartFile file, UUID productId) {
        ProductImageFileValidator.ValidatedImage validated = fileValidator.validate(file);
        String filename = UUID.randomUUID() + "." + validated.extension();
        try {
            Files.createDirectories(storageRoot);
            Path target = resolveSafePath(filename);
            Files.write(target, validated.bytes());
            return new StoredProductImage(
                    LOCAL_URL_PREFIX + filename,
                    ImageStorageProvider.LOCAL,
                    filename);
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
        return new StoredImage(resource, fileValidator.mediaTypeForFilename(filename));
    }

    @Override
    public void deleteProductImage(ImageStorageProvider storageProvider, String storageKey, String imageUrl) {
        String filename = extractSafeFilename(storageKey, imageUrl);
        if (filename == null) {
            return;
        }
        try {
            Files.deleteIfExists(resolveSafePath(filename));
        } catch (IOException ignored) {
            // Avoid failing DB operations if the file was already removed from disk
        }
    }

    private String extractSafeFilename(String storageKey, String imageUrl) {
        if (storageKey != null && SAFE_FILENAME.matcher(storageKey).matches()) {
            return storageKey;
        }
        if (imageUrl == null) {
            return null;
        }
        int lastSlash = imageUrl.lastIndexOf('/');
        String filename = (lastSlash >= 0) ? imageUrl.substring(lastSlash + 1) : imageUrl;
        return SAFE_FILENAME.matcher(filename).matches() ? filename : null;
    }

    private Path resolveSafePath(String filename) {
        Path resolved = storageRoot.resolve(filename).normalize();
        if (!resolved.startsWith(storageRoot)) {
            throw new BadRequestException("Invalid file path");
        }
        return resolved;
    }
}
