package com.agriconnect.backend.service.impl;

import com.agriconnect.backend.dto.ProductImageResponse;
import com.agriconnect.backend.entity.FarmerProfile;
import com.agriconnect.backend.entity.Product;
import com.agriconnect.backend.entity.ProductImage;
import com.agriconnect.backend.enums.ImageStorageProvider;
import com.agriconnect.backend.exception.BadRequestException;
import com.agriconnect.backend.exception.InvalidStateException;
import com.agriconnect.backend.exception.ResourceNotFoundException;
import com.agriconnect.backend.mapper.ProductImageMapper;
import com.agriconnect.backend.repository.FarmerProfileRepository;
import com.agriconnect.backend.repository.ProductImageRepository;
import com.agriconnect.backend.repository.ProductRepository;
import com.agriconnect.backend.service.FileStorageService;
import com.agriconnect.backend.service.ProductImageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

@Service
public class ProductImageServiceImpl implements ProductImageService {

    private static final Logger log = LoggerFactory.getLogger(ProductImageServiceImpl.class);
    public static final int MAX_IMAGES_PER_PRODUCT = 5;

    private final ProductRepository productRepository;
    private final FarmerProfileRepository farmerProfileRepository;
    private final ProductImageRepository productImageRepository;
    private final FileStorageService fileStorageService;
    private final ProductImageMapper productImageMapper;
    private final ProductImageFileValidator fileValidator;
    private final TransactionOperations readTx;
    private final TransactionOperations writeTx;

    @Autowired
    public ProductImageServiceImpl(ProductRepository productRepository,
                                   FarmerProfileRepository farmerProfileRepository,
                                   ProductImageRepository productImageRepository,
                                   FileStorageService fileStorageService,
                                   ProductImageMapper productImageMapper,
                                   ProductImageFileValidator fileValidator,
                                   PlatformTransactionManager transactionManager) {
        this(
                productRepository,
                farmerProfileRepository,
                productImageRepository,
                fileStorageService,
                productImageMapper,
                fileValidator,
                buildReadTemplate(transactionManager),
                buildWriteTemplate(transactionManager));
    }

    public ProductImageServiceImpl(ProductRepository productRepository,
                                   FarmerProfileRepository farmerProfileRepository,
                                   ProductImageRepository productImageRepository,
                                   FileStorageService fileStorageService,
                                   ProductImageMapper productImageMapper) {
        this(
                productRepository,
                farmerProfileRepository,
                productImageRepository,
                fileStorageService,
                productImageMapper,
                new ProductImageFileValidator(),
                TransactionOperations.withoutTransaction(),
                TransactionOperations.withoutTransaction());
    }

    public ProductImageServiceImpl(ProductRepository productRepository,
                                   FarmerProfileRepository farmerProfileRepository,
                                   ProductImageRepository productImageRepository,
                                   FileStorageService fileStorageService,
                                   ProductImageMapper productImageMapper,
                                   ProductImageFileValidator fileValidator,
                                   TransactionOperations readTx,
                                   TransactionOperations writeTx) {
        this.productRepository = productRepository;
        this.farmerProfileRepository = farmerProfileRepository;
        this.productImageRepository = productImageRepository;
        this.fileStorageService = fileStorageService;
        this.productImageMapper = productImageMapper;
        this.fileValidator = fileValidator != null ? fileValidator : new ProductImageFileValidator();
        this.readTx = readTx != null ? readTx : TransactionOperations.withoutTransaction();
        this.writeTx = writeTx != null ? writeTx : TransactionOperations.withoutTransaction();
    }

    @Override
    public ProductImageResponse upload(UUID userId, UUID productId, MultipartFile file, boolean primary) {
        // Short read-only pre-check releases DB connection before validating/uploading externally
        readTx.executeWithoutResult(status -> {
            Product product = findOwnedProduct(userId, productId, false);
            assertUploadAllowed(product, productImageRepository.countByProductId(productId));
        });

        fileValidator.validate(file);

        // External storage upload executes completely outside any database write transaction
        FileStorageService.StoredProductImage stored = fileStorageService.storeProductImage(file, productId);
        AtomicBoolean compensated = new AtomicBoolean(false);

        try {
            return writeTx.execute(status -> {
                registerUploadCompensation(productId, stored, compensated);

                // Serialize concurrent uploads per product and recheck ownership, status, and 5-image cap
                Product lockedProduct = findOwnedProduct(userId, productId, true);
                List<ProductImage> existingImages = productImageRepository.findByProductIdOrderBySortOrderAsc(productId);
                assertUploadAllowed(lockedProduct, existingImages.size());

                boolean shouldBePrimary = existingImages.isEmpty() || primary;
                int nextSortOrder = existingImages.isEmpty()
                        ? 0
                        : existingImages.getLast().getSortOrder() + 1;

                if (shouldBePrimary) {
                    clearCurrentPrimary(productId);
                }

                ProductImage image = new ProductImage();
                image.setProduct(lockedProduct);
                image.setImageUrl(stored.imageUrl());
                image.setStorageProvider(stored.storageProvider());
                image.setStorageKey(stored.storageKey());
                image.setPrimaryImage(shouldBePrimary);
                image.setSortOrder(nextSortOrder);

                return productImageMapper.toResponse(productImageRepository.saveAndFlush(image));
            });
        } catch (RuntimeException ex) {
            if (compensated.compareAndSet(false, true)) {
                compensateStoredUpload(productId, stored);
            }
            throw ex;
        }
    }

    @Override
    public ProductImageResponse replace(UUID userId, UUID productId, UUID imageId, MultipartFile file) {
        // Short read-only pre-check releases DB connection before validating/uploading externally
        readTx.executeWithoutResult(status -> {
            Product product = findOwnedProduct(userId, productId, false);
            assertReplaceAllowed(product);
            productImageRepository.findByIdAndProductId(imageId, productId)
                    .orElseThrow(() -> new ResourceNotFoundException("Product image not found"));
        });

        fileValidator.validate(file);

        // External storage upload executes completely outside any database write transaction
        FileStorageService.StoredProductImage stored = fileStorageService.storeProductImage(file, productId);
        AtomicBoolean compensated = new AtomicBoolean(false);
        AtomicReference<CleanupTarget> oldTargetRef = new AtomicReference<>();

        ProductImageResponse response;
        try {
            response = writeTx.execute(status -> {
                registerUploadCompensation(productId, stored, compensated);

                // Serialize concurrent mutations on this product and capture latest asset metadata inside the lock
                Product lockedProduct = findOwnedProduct(userId, productId, true);
                assertReplaceAllowed(lockedProduct);
                ProductImage existing = productImageRepository.findByIdAndProductId(imageId, productId)
                        .orElseThrow(() -> new ResourceNotFoundException("Product image not found"));

                CleanupTarget oldTarget = new CleanupTarget(
                        existing.getStorageProvider(), existing.getStorageKey(), existing.getImageUrl());
                oldTargetRef.set(oldTarget);

                existing.setImageUrl(stored.imageUrl());
                existing.setStorageProvider(stored.storageProvider());
                existing.setStorageKey(stored.storageKey());

                ProductImage saved = productImageRepository.saveAndFlush(existing);
                registerPostCommitDelete(productId, imageId, oldTarget);
                return productImageMapper.toResponse(saved);
            });
        } catch (RuntimeException ex) {
            if (compensated.compareAndSet(false, true)) {
                compensateStoredUpload(productId, stored);
            }
            throw ex;
        }

        // When no Spring transaction synchronization is active (for example plain unit tests), clean up old asset immediately.
        CleanupTarget oldTarget = oldTargetRef.get();
        if (oldTarget != null && !TransactionSynchronizationManager.isSynchronizationActive() && oldTarget.markExecuted()) {
            executePostCommitDelete(productId, imageId, oldTarget);
        }
        return response;
    }

    @Override
    public List<ProductImageResponse> list(UUID userId, UUID productId) {
        return readTx.execute(status -> {
            findOwnedProduct(userId, productId, false);
            return productImageRepository.findByProductIdOrderBySortOrderAsc(productId).stream()
                    .map(productImageMapper::toResponse)
                    .toList();
        });
    }

    @Override
    public ProductImageResponse setPrimary(UUID userId, UUID productId, UUID imageId) {
        return writeTx.execute(status -> {
            findOwnedProduct(userId, productId, true);
            ProductImage image = productImageRepository.findByIdAndProductId(imageId, productId)
                    .orElseThrow(() -> new ResourceNotFoundException("Product image not found"));

            if (image.isPrimaryImage()) {
                return productImageMapper.toResponse(image);
            }

            clearCurrentPrimary(productId);
            image.setPrimaryImage(true);
            return productImageMapper.toResponse(productImageRepository.saveAndFlush(image));
        });
    }

    @Override
    public void delete(UUID userId, UUID productId, UUID imageId) {
        CleanupTarget target = writeTx.execute(status -> {
            findOwnedProduct(userId, productId, true);
            ProductImage image = productImageRepository.findByIdAndProductId(imageId, productId)
                    .orElseThrow(() -> new ResourceNotFoundException("Product image not found"));

            boolean wasPrimary = image.isPrimaryImage();
            CleanupTarget cleanupTarget = new CleanupTarget(
                    image.getStorageProvider(), image.getStorageKey(), image.getImageUrl());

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

            registerPostCommitDelete(productId, imageId, cleanupTarget);
            return cleanupTarget;
        });

        // When no Spring transaction synchronization is active (for example plain unit tests), run immediately.
        if (target != null && !TransactionSynchronizationManager.isSynchronizationActive() && target.markExecuted()) {
            executePostCommitDelete(productId, imageId, target);
        }
    }

    private void registerUploadCompensation(UUID productId,
                                            FileStorageService.StoredProductImage stored,
                                            AtomicBoolean compensated) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int completionStatus) {
                    if (completionStatus != STATUS_COMMITTED && compensated.compareAndSet(false, true)) {
                        compensateStoredUpload(productId, stored);
                    }
                }
            });
        }
    }

    private void registerPostCommitDelete(UUID productId, UUID imageId, CleanupTarget cleanupTarget) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    if (cleanupTarget.markExecuted()) {
                        executePostCommitDelete(productId, imageId, cleanupTarget);
                    }
                }
            });
        }
    }

    private void assertUploadAllowed(Product product, long currentImageCount) {
        if (!product.isActive()) {
            throw new InvalidStateException("Cannot upload images for a deleted product");
        }
        if (currentImageCount >= MAX_IMAGES_PER_PRODUCT) {
            throw new BadRequestException("A product can have at most " + MAX_IMAGES_PER_PRODUCT + " images");
        }
    }

    private void assertReplaceAllowed(Product product) {
        if (!product.isActive()) {
            throw new InvalidStateException("Cannot replace images for a deleted product");
        }
    }

    private void compensateStoredUpload(UUID productId, FileStorageService.StoredProductImage stored) {
        try {
            fileStorageService.deleteProductImage(
                    stored.storageProvider(), stored.storageKey(), stored.imageUrl());
        } catch (RuntimeException cleanupEx) {
            log.error("Failed compensating image cleanup for productId={}, provider={}, storageKey={}",
                    productId, stored.storageProvider(), stored.storageKey(), cleanupEx);
        }
    }

    private void executePostCommitDelete(UUID productId, UUID imageId, CleanupTarget target) {
        try {
            fileStorageService.deleteProductImage(target.provider(), target.storageKey(), target.imageUrl());
        } catch (RuntimeException cleanupEx) {
            log.error("Post-commit image cleanup failed (DB changes already committed; orphaned asset requires reconciliation) for productId={}, imageId={}, provider={}, storageKey={}",
                    productId, imageId, target.provider(), target.storageKey(), cleanupEx);
        }
    }

    private void clearCurrentPrimary(UUID productId) {
        productImageRepository.findByProductIdAndPrimaryImageTrue(productId)
                .ifPresent(current -> {
                    current.setPrimaryImage(false);
                    productImageRepository.saveAndFlush(current);
                });
    }

    private Product findOwnedProduct(UUID userId, UUID productId, boolean lockForUpdate) {
        FarmerProfile farmer = farmerProfileRepository.findByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Farmer profile not found"));
        Product product = (lockForUpdate
                ? productRepository.findByIdForUpdate(productId)
                : productRepository.findWithDetailsById(productId))
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
        if (!product.getFarmer().getId().equals(farmer.getId())) {
            throw new AccessDeniedException("You do not own this product");
        }
        return product;
    }

    private static TransactionOperations buildReadTemplate(PlatformTransactionManager transactionManager) {
        if (transactionManager == null) {
            return TransactionOperations.withoutTransaction();
        }
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setReadOnly(true);
        return template;
    }

    private static TransactionOperations buildWriteTemplate(PlatformTransactionManager transactionManager) {
        if (transactionManager == null) {
            return TransactionOperations.withoutTransaction();
        }
        return new TransactionTemplate(transactionManager);
    }

    private record CleanupTarget(
            ImageStorageProvider provider,
            String storageKey,
            String imageUrl,
            AtomicBoolean executed
    ) {
        private CleanupTarget(ImageStorageProvider provider, String storageKey, String imageUrl) {
            this(provider, storageKey, imageUrl, new AtomicBoolean(false));
        }

        private boolean markExecuted() {
            return executed.compareAndSet(false, true);
        }
    }
}
