package com.agriconnect.backend.service.impl;

import com.agriconnect.backend.dto.ProductImageResponse;
import com.agriconnect.backend.entity.FarmerProfile;
import com.agriconnect.backend.entity.Product;
import com.agriconnect.backend.entity.ProductImage;
import com.agriconnect.backend.exception.BadRequestException;
import com.agriconnect.backend.exception.InvalidStateException;
import com.agriconnect.backend.exception.ResourceNotFoundException;
import com.agriconnect.backend.mapper.ProductImageMapper;
import com.agriconnect.backend.repository.FarmerProfileRepository;
import com.agriconnect.backend.repository.ProductImageRepository;
import com.agriconnect.backend.repository.ProductRepository;
import com.agriconnect.backend.service.FileStorageService;
import com.agriconnect.backend.service.ProductImageService;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

@Service
public class ProductImageServiceImpl implements ProductImageService {

    public static final int MAX_IMAGES_PER_PRODUCT = 5;
    private static final String IMAGE_URL_PREFIX = "/api/product-images/";

    private final ProductRepository productRepository;
    private final FarmerProfileRepository farmerProfileRepository;
    private final ProductImageRepository productImageRepository;
    private final FileStorageService fileStorageService;
    private final ProductImageMapper productImageMapper;

    public ProductImageServiceImpl(ProductRepository productRepository,
                                   FarmerProfileRepository farmerProfileRepository,
                                   ProductImageRepository productImageRepository,
                                   FileStorageService fileStorageService,
                                   ProductImageMapper productImageMapper) {
        this.productRepository = productRepository;
        this.farmerProfileRepository = farmerProfileRepository;
        this.productImageRepository = productImageRepository;
        this.fileStorageService = fileStorageService;
        this.productImageMapper = productImageMapper;
    }

    @Override
    @Transactional
    public ProductImageResponse upload(UUID userId, UUID productId, MultipartFile file, boolean primary) {
        Product product = findOwnedProduct(userId, productId);
        if (!product.isActive()) {
            throw new InvalidStateException("Cannot upload images for a deleted product");
        }

        List<ProductImage> existingImages = productImageRepository.findByProductIdOrderBySortOrderAsc(productId);
        if (existingImages.size() >= MAX_IMAGES_PER_PRODUCT) {
            throw new BadRequestException("A product can have at most " + MAX_IMAGES_PER_PRODUCT + " images");
        }

        boolean shouldBePrimary = existingImages.isEmpty() || primary;
        int nextSortOrder = existingImages.isEmpty()
                ? 0
                : existingImages.getLast().getSortOrder() + 1;

        String filename = fileStorageService.storeProductImage(file);
        String imageUrl = IMAGE_URL_PREFIX + filename;

        try {
            if (shouldBePrimary) {
                clearCurrentPrimary(productId);
            }

            ProductImage image = new ProductImage();
            image.setProduct(product);
            image.setImageUrl(imageUrl);
            image.setPrimaryImage(shouldBePrimary);
            image.setSortOrder(nextSortOrder);

            return productImageMapper.toResponse(productImageRepository.saveAndFlush(image));
        } catch (RuntimeException ex) {
            fileStorageService.deleteProductImageByUrl(imageUrl);
            throw ex;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProductImageResponse> list(UUID userId, UUID productId) {
        findOwnedProduct(userId, productId);
        return productImageRepository.findByProductIdOrderBySortOrderAsc(productId).stream()
                .map(productImageMapper::toResponse)
                .toList();
    }

    @Override
    @Transactional
    public ProductImageResponse setPrimary(UUID userId, UUID productId, UUID imageId) {
        findOwnedProduct(userId, productId);
        ProductImage image = productImageRepository.findByIdAndProductId(imageId, productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product image not found"));

        if (image.isPrimaryImage()) {
            return productImageMapper.toResponse(image);
        }

        clearCurrentPrimary(productId);
        image.setPrimaryImage(true);
        return productImageMapper.toResponse(productImageRepository.saveAndFlush(image));
    }

    @Override
    @Transactional
    public void delete(UUID userId, UUID productId, UUID imageId) {
        findOwnedProduct(userId, productId);
        ProductImage image = productImageRepository.findByIdAndProductId(imageId, productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product image not found"));

        boolean wasPrimary = image.isPrimaryImage();
        String imageUrl = image.getImageUrl();

        productImageRepository.delete(image);
        productImageRepository.flush();

        if (wasPrimary) {
            List<ProductImage> remaining = productImageRepository.findByProductIdOrderBySortOrderAsc(productId);
            if (!remaining.isEmpty()) {
                ProductImage nextPrimary = remaining.getFirst();
                nextPrimary.setPrimaryImage(true);
                productImageRepository.saveAndFlush(nextPrimary);
            }
        }

        fileStorageService.deleteProductImageByUrl(imageUrl);
    }

    private void clearCurrentPrimary(UUID productId) {
        productImageRepository.findByProductIdAndPrimaryImageTrue(productId)
                .ifPresent(current -> {
                    current.setPrimaryImage(false);
                    productImageRepository.saveAndFlush(current);
                });
    }

    private Product findOwnedProduct(UUID userId, UUID productId) {
        FarmerProfile farmer = farmerProfileRepository.findByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Farmer profile not found"));
        Product product = productRepository.findWithDetailsById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
        if (!product.getFarmer().getId().equals(farmer.getId())) {
            throw new AccessDeniedException("You do not own this product");
        }
        return product;
    }
}
