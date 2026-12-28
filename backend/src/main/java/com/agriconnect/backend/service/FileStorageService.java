package com.agriconnect.backend.service;

import com.agriconnect.backend.enums.ImageStorageProvider;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

public interface FileStorageService {

    record StoredImage(Resource resource, MediaType mediaType) {
    }

    record StoredProductImage(String imageUrl, ImageStorageProvider storageProvider, String storageKey) {
    }

    StoredProductImage storeProductImage(MultipartFile file, UUID productId);

    default StoredProductImage storeProductImage(MultipartFile file) {
        return storeProductImage(file, null);
    }

    StoredImage loadProductImage(String filename);

    void deleteProductImage(ImageStorageProvider storageProvider, String storageKey, String imageUrl);

    default void deleteProductImageByUrl(String imageUrl) {
        deleteProductImage(ImageStorageProvider.LOCAL, null, imageUrl);
    }
}
