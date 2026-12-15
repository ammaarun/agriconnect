package com.agriconnect.backend.service;

import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.web.multipart.MultipartFile;

public interface FileStorageService {

    record StoredImage(Resource resource, MediaType mediaType) {
    }

    String storeProductImage(MultipartFile file);

    StoredImage loadProductImage(String filename);

    void deleteProductImageByUrl(String imageUrl);
}
