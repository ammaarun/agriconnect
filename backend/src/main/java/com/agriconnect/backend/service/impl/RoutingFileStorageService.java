package com.agriconnect.backend.service.impl;

import com.agriconnect.backend.config.CloudinaryProperties;
import com.agriconnect.backend.enums.ImageStorageProvider;
import com.agriconnect.backend.service.FileStorageService;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.util.Locale;
import java.util.UUID;

@Service
@Primary
public class RoutingFileStorageService implements FileStorageService {

    private static final Logger log = LoggerFactory.getLogger(RoutingFileStorageService.class);

    private final LocalFileStorageService localFileStorageService;
    private final CloudinaryFileStorageService cloudinaryFileStorageService;
    private final CloudinaryProperties cloudinaryProperties;
    private final ImageStorageProvider activeProvider;

    public RoutingFileStorageService(LocalFileStorageService localFileStorageService,
                                     CloudinaryFileStorageService cloudinaryFileStorageService,
                                     CloudinaryProperties cloudinaryProperties,
                                     @Value("${app.storage.provider:local}") String configuredProvider) {
        this.localFileStorageService = localFileStorageService;
        this.cloudinaryFileStorageService = cloudinaryFileStorageService;
        this.cloudinaryProperties = cloudinaryProperties;
        this.activeProvider = parseProvider(configuredProvider);
    }

    @PostConstruct
    public void validateConfiguration() {
        if (activeProvider == ImageStorageProvider.CLOUDINARY) {
            cloudinaryProperties.validateConfigured();
        }
        log.info("Product image storage provider initialized: {}", activeProvider);
    }

    public ImageStorageProvider getActiveProvider() {
        return activeProvider;
    }

    @Override
    public StoredProductImage storeProductImage(MultipartFile file, UUID productId) {
        if (activeProvider == ImageStorageProvider.CLOUDINARY) {
            return cloudinaryFileStorageService.storeProductImage(file, productId);
        }
        return localFileStorageService.storeProductImage(file, productId);
    }

    @Override
    public StoredImage loadProductImage(String filename) {
        return localFileStorageService.loadProductImage(filename);
    }

    @Override
    public void deleteProductImage(ImageStorageProvider storageProvider, String storageKey, String imageUrl) {
        ImageStorageProvider effectiveProvider = storageProvider != null
                ? storageProvider
                : ImageStorageProvider.LOCAL;
        if (effectiveProvider == ImageStorageProvider.CLOUDINARY) {
            cloudinaryFileStorageService.deleteByPublicId(storageKey);
            return;
        }
        localFileStorageService.deleteProductImage(ImageStorageProvider.LOCAL, storageKey, imageUrl);
    }

    private ImageStorageProvider parseProvider(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalStateException(
                    "app.storage.provider must be specified explicitly as 'local' or 'cloudinary'");
        }
        try {
            return ImageStorageProvider.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new IllegalStateException(
                    "Unsupported app.storage.provider '" + raw + "'. Expected 'local' or 'cloudinary'", ex);
        }
    }
}
