package com.agriconnect.backend.controller;

import com.agriconnect.backend.entity.Category;
import com.agriconnect.backend.entity.FarmerProfile;
import com.agriconnect.backend.entity.Product;
import com.agriconnect.backend.entity.ProductImage;
import com.agriconnect.backend.entity.User;
import com.agriconnect.backend.enums.ApprovalStatus;
import com.agriconnect.backend.enums.FarmingType;
import com.agriconnect.backend.enums.ImageStorageProvider;
import com.agriconnect.backend.enums.MeasurementUnit;
import com.agriconnect.backend.enums.Role;
import com.agriconnect.backend.exception.BadRequestException;
import com.agriconnect.backend.exception.ResourceNotFoundException;
import com.agriconnect.backend.repository.CategoryRepository;
import com.agriconnect.backend.repository.FarmerProfileRepository;
import com.agriconnect.backend.repository.ProductImageRepository;
import com.agriconnect.backend.repository.ProductRepository;
import com.agriconnect.backend.repository.UserRepository;
import com.agriconnect.backend.service.ProductImageService;
import com.agriconnect.backend.support.ImageTestFixtures;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class CloudinaryProductImageApiTests {

    private static HttpServer mockCloudinaryServer;
    private static ExecutorService mockServerExecutor;
    private static final List<String> destroyBodies = Collections.synchronizedList(new ArrayList<>());
    private static final List<String> uploadedPublicIds = Collections.synchronizedList(new ArrayList<>());
    private static final AtomicInteger destroyStatus = new AtomicInteger(200);
    private static final AtomicInteger uploadStatus = new AtomicInteger(200);
    private static final AtomicReference<CyclicBarrier> uploadBarrier = new AtomicReference<>();
    private static final AtomicReference<CountDownLatch> uploadStartedLatch = new AtomicReference<>();

    @TempDir
    static Path tempLegacyDir;

    @BeforeAll
    static void startMockCloudinary() throws Exception {
        mockCloudinaryServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        mockCloudinaryServer.createContext("/v1_1/test-cloud/image/upload", exchange -> {
            exchange.getRequestBody().readAllBytes();
            CountDownLatch started = uploadStartedLatch.get();
            if (started != null) {
                started.countDown();
            }
            CyclicBarrier barrier = uploadBarrier.get();
            if (barrier != null) {
                try {
                    barrier.await(5, TimeUnit.SECONDS);
                } catch (Exception ignored) {
                    Thread.currentThread().interrupt();
                }
            }
            int status = uploadStatus.get();
            if (status >= 400) {
                byte[] errOut = "{\"error\":{\"message\":\"upload_failed\"}}".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(status, errOut.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(errOut);
                }
                return;
            }
            String publicId = "agriconnect/products/it/" + UUID.randomUUID();
            uploadedPublicIds.add(publicId);
            String json = """
                    {"public_id":"%s","secure_url":"https://res.cloudinary.com/test-cloud/image/upload/v1/%s.png"}
                    """.formatted(publicId, publicId);
            byte[] out = json.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, out.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(out);
            }
        });
        mockCloudinaryServer.createContext("/v1_1/test-cloud/image/destroy", exchange -> {
            destroyBodies.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            int status = destroyStatus.get();
            String json = status >= 400 ? "{\"error\":\"destroy_failed\"}" : "{\"result\":\"ok\"}";
            byte[] out = json.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, out.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(out);
            }
        });
        mockServerExecutor = Executors.newCachedThreadPool();
        mockCloudinaryServer.setExecutor(mockServerExecutor);
        mockCloudinaryServer.start();
    }

    @AfterAll
    static void stopMockCloudinary() {
        if (mockCloudinaryServer != null) {
            mockCloudinaryServer.stop(0);
        }
        if (mockServerExecutor != null) {
            mockServerExecutor.shutdownNow();
        }
    }

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        registry.add("app.storage.provider", () -> "cloudinary");
        registry.add("app.storage.product-images-dir", () -> tempLegacyDir.toAbsolutePath().toString());
        registry.add("app.storage.cloudinary.cloud-name", () -> "test-cloud");
        registry.add("app.storage.cloudinary.api-key", () -> "test-key");
        registry.add("app.storage.cloudinary.api-secret", () -> "test-secret");
        registry.add("app.storage.cloudinary.upload-base-url",
                () -> "http://127.0.0.1:" + mockCloudinaryServer.getAddress().getPort());
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ProductImageService productImageService;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private FarmerProfileRepository farmerProfileRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private ProductImageRepository productImageRepository;

    private final List<UUID> createdProductIds = new ArrayList<>();
    private final List<UUID> createdCategoryIds = new ArrayList<>();
    private final List<UUID> createdFarmerIds = new ArrayList<>();
    private final List<UUID> createdUserIds = new ArrayList<>();

    private FarmerProfile farmer;
    private Product product;

    private static final byte[] VALID_PNG_BYTES = ImageTestFixtures.validPngBytes();

    @BeforeEach
    void setUp() {
        destroyBodies.clear();
        uploadedPublicIds.clear();
        destroyStatus.set(200);
        uploadStatus.set(200);
        uploadBarrier.set(null);
        uploadStartedLatch.set(null);

        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User user = new User();
        user.setEmail("cly.farmer." + suffix + "@test.local");
        user.setPasswordHash("hashed");
        user.setFullName("CLY Test Farmer");
        user.setPhone("9988776655");
        user.setRole(Role.FARMER);
        user = userRepository.saveAndFlush(user);
        createdUserIds.add(user.getId());

        farmer = new FarmerProfile();
        farmer.setUser(user);
        farmer.setFarmName("Cloudinary Valley Farm");
        farmer.setCity("Nashik");
        farmer.setState("Maharashtra");
        farmer.setApprovalStatus(ApprovalStatus.APPROVED);
        farmer = farmerProfileRepository.saveAndFlush(farmer);
        createdFarmerIds.add(farmer.getId());

        Category category = new Category();
        category.setName("CLY Produce " + suffix);
        category.setSlug("cly-produce-" + suffix);
        category.setActive(true);
        category = categoryRepository.saveAndFlush(category);
        createdCategoryIds.add(category.getId());

        product = new Product();
        product.setFarmer(farmer);
        product.setCategory(category);
        product.setName("Nashik Grapes");
        product.setPrice(new BigDecimal("140.00"));
        product.setUnit(MeasurementUnit.KG);
        product.setAvailableQuantity(new BigDecimal("20.00"));
        product.setFarmingType(FarmingType.ORGANIC);
        product.setActive(true);
        product = productRepository.saveAndFlush(product);
        createdProductIds.add(product.getId());
    }

    @AfterEach
    void tearDown() {
        uploadBarrier.set(null);
        for (UUID pid : createdProductIds) {
            productImageRepository.deleteAll(productImageRepository.findByProductIdOrderBySortOrderAsc(pid));
        }
        productRepository.deleteAllById(createdProductIds);
        categoryRepository.deleteAllById(createdCategoryIds);
        farmerProfileRepository.deleteAllById(createdFarmerIds);
        userRepository.deleteAllById(createdUserIds);
        createdProductIds.clear();
        createdCategoryIds.clear();
        createdFarmerIds.clear();
        createdUserIds.clear();
    }

    @Test
    void uploadSetPrimaryAndDelete_cloudinaryProvider_persistsMetadataAndRoutesDeleteAfterCommit() throws Exception {
        MockMultipartFile firstFile = new MockMultipartFile("file", "grape1.png", "image/png", VALID_PNG_BYTES);
        MockMultipartFile secondFile = new MockMultipartFile("file", "grape2.png", "image/png", VALID_PNG_BYTES);

        mockMvc.perform(multipart("/api/farmer/products/{id}/images", product.getId())
                        .file(firstFile)
                        .with(farmerJwt(farmer)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.storageProvider").value("CLOUDINARY"))
                .andExpect(jsonPath("$.imageUrl").value(org.hamcrest.Matchers.startsWith("https://res.cloudinary.com/")))
                .andExpect(jsonPath("$.primary").value(true));

        mockMvc.perform(multipart("/api/farmer/products/{id}/images", product.getId())
                        .file(secondFile)
                        .with(farmerJwt(farmer)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.primary").value(false));

        // Successful commit never triggers upload compensation
        assertThat(destroyBodies).isEmpty();

        List<ProductImage> saved = productImageRepository.findByProductIdOrderBySortOrderAsc(product.getId());
        assertThat(saved).hasSize(2);
        ProductImage first = saved.get(0);
        ProductImage second = saved.get(1);
        assertThat(first.getStorageProvider()).isEqualTo(ImageStorageProvider.CLOUDINARY);
        assertThat(first.getStorageKey()).startsWith("agriconnect/products/it/");

        mockMvc.perform(patch("/api/farmer/products/{id}/images/{imageId}/primary", product.getId(), second.getId())
                        .with(farmerJwt(farmer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.primary").value(true));

        mockMvc.perform(delete("/api/farmer/products/{id}/images/{imageId}", product.getId(), second.getId())
                        .with(farmerJwt(farmer)))
                .andExpect(status().isNoContent());

        assertThat(destroyBodies).hasSize(1);
        assertThat(URLDecoder.decode(destroyBodies.getFirst(), StandardCharsets.UTF_8))
                .contains("invalidate=true")
                .contains("public_id=" + second.getStorageKey());
    }

    @Test
    void uploadTransactionRollback_triggersAfterCompletionCompensationOnceAndHandlesCleanupFailure() {
        MockMultipartFile file = new MockMultipartFile("file", "rollback.png", "image/png", VALID_PNG_BYTES);
        TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);

        txTemplate.executeWithoutResult(status -> {
            productImageService.upload(farmer.getUser().getId(), product.getId(), file, true);
            status.setRollbackOnly();
        });

        assertThat(uploadedPublicIds).hasSize(1);
        assertThat(destroyBodies).hasSize(1);
        assertThat(URLDecoder.decode(destroyBodies.getFirst(), StandardCharsets.UTF_8))
                .contains("public_id=" + uploadedPublicIds.getFirst());
        assertThat(productImageRepository.countByProductId(product.getId())).isZero();

        // When compensating destroy fails during rollback, rollback completes cleanly without masking TX behavior
        destroyBodies.clear();
        destroyStatus.set(500);
        txTemplate.executeWithoutResult(status -> {
            productImageService.upload(farmer.getUser().getId(), product.getId(), file, false);
            status.setRollbackOnly();
        });
        assertThat(destroyBodies).hasSize(1);
        assertThat(productImageRepository.countByProductId(product.getId())).isZero();
    }

    @Test
    void deleteLifecycle_skipsDestroyOnRollbackAndCommitsDbWhenPostCommitDestroyFails() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "del-tx.png", "image/png", VALID_PNG_BYTES);
        mockMvc.perform(multipart("/api/farmer/products/{id}/images", product.getId())
                        .file(file)
                        .with(farmerJwt(farmer)))
                .andExpect(status().isCreated());

        ProductImage saved = productImageRepository.findByProductIdOrderBySortOrderAsc(product.getId()).getFirst();

        // Rolled-back delete must NEVER invoke Cloudinary destroy
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            productImageService.delete(farmer.getUser().getId(), product.getId(), saved.getId());
            status.setRollbackOnly();
        });

        assertThat(destroyBodies).isEmpty();
        assertThat(productImageRepository.countByProductId(product.getId())).isEqualTo(1);

        // Committed delete with failing remote Cloudinary destroy keeps DB deletion committed
        destroyStatus.set(500);
        mockMvc.perform(delete("/api/farmer/products/{id}/images/{imageId}", product.getId(), saved.getId())
                        .with(farmerJwt(farmer)))
                .andExpect(status().isNoContent());

        assertThat(destroyBodies).hasSize(1);
        assertThat(productImageRepository.countByProductId(product.getId())).isZero();
    }

    @Test
    void concurrentUploadsAtFourImages_pessimisticLockEnforcesFiveLimitAndCompensatesRejectedUpload()
            throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "concurrent.png", "image/png", VALID_PNG_BYTES);
        for (int i = 0; i < 4; i++) {
            mockMvc.perform(multipart("/api/farmer/products/{id}/images", product.getId())
                            .file(file)
                            .with(farmerJwt(farmer)))
                    .andExpect(status().isCreated());
        }
        assertThat(destroyBodies).isEmpty();
        uploadedPublicIds.clear();

        // Force both threads to pass pre-check and complete Cloudinary upload before racing for Product row lock
        uploadBarrier.set(new CyclicBarrier(2));
        CountDownLatch startLatch = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<Throwable> f1 = pool.submit(() -> runConcurrentUpload(startLatch, file));
            Future<Throwable> f2 = pool.submit(() -> runConcurrentUpload(startLatch, file));
            startLatch.countDown();

            Throwable r1 = f1.get(15, TimeUnit.SECONDS);
            Throwable r2 = f2.get(15, TimeUnit.SECONDS);

            List<Throwable> errors = new ArrayList<>();
            if (r1 != null) {
                errors.add(r1);
            }
            if (r2 != null) {
                errors.add(r2);
            }

            assertThat(errors).hasSize(1);
            assertThat(errors.getFirst())
                    .isInstanceOf(BadRequestException.class)
                    .hasMessage("A product can have at most 5 images");
        } finally {
            pool.shutdownNow();
        }

        List<ProductImage> finalImages = productImageRepository.findByProductIdOrderBySortOrderAsc(product.getId());
        assertThat(finalImages).hasSize(5);
        assertThat(finalImages.stream().filter(ProductImage::isPrimaryImage).count()).isEqualTo(1);
        assertThat(uploadedPublicIds).hasSize(2);
        assertThat(destroyBodies).hasSize(1);
    }

    @Test
    void deleteLegacyLocalImage_whileCloudinaryActive_routesDeletionLocallyWithoutCallingCloudinary() throws Exception {
        String legacyFilename = UUID.randomUUID() + ".png";
        Path legacyFile = tempLegacyDir.resolve(legacyFilename);
        Files.write(legacyFile, VALID_PNG_BYTES);

        ProductImage legacy = new ProductImage();
        legacy.setProduct(product);
        legacy.setImageUrl("/api/product-images/" + legacyFilename);
        legacy.setStorageProvider(ImageStorageProvider.LOCAL);
        legacy.setStorageKey(legacyFilename);
        legacy.setPrimaryImage(true);
        legacy.setSortOrder(0);
        legacy = productImageRepository.saveAndFlush(legacy);

        mockMvc.perform(delete("/api/farmer/products/{id}/images/{imageId}", product.getId(), legacy.getId())
                        .with(farmerJwt(farmer)))
                .andExpect(status().isNoContent());

        assertThat(Files.exists(legacyFile)).isFalse();
        assertThat(destroyBodies).isEmpty();
    }

    @Test
    void replaceImage_cloudinaryPrimaryAndSecondaryAndAtFiveLimit_updatesInPlaceAndDeletesOldAsset()
            throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "slot.png", "image/png", VALID_PNG_BYTES);
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(multipart("/api/farmer/products/{id}/images", product.getId())
                            .file(file)
                            .param("primary", String.valueOf(i == 0))
                            .with(farmerJwt(farmer)))
                    .andExpect(status().isCreated());
        }

        List<ProductImage> initial = productImageRepository.findByProductIdOrderBySortOrderAsc(product.getId());
        assertThat(initial).hasSize(5);
        ProductImage primarySlot = initial.get(0);
        ProductImage secondarySlot = initial.get(3);
        String oldPrimaryKey = primarySlot.getStorageKey();
        String oldPrimaryUrl = primarySlot.getImageUrl();
        String oldSecondaryKey = secondarySlot.getStorageKey();

        MockMultipartFile replacementPrimary = new MockMultipartFile(
                "file", "new-primary.png", "image/png", VALID_PNG_BYTES);
        mockMvc.perform(multipart(HttpMethod.PUT, "/api/farmer/products/{id}/images/{imageId}",
                        product.getId(), primarySlot.getId())
                        .file(replacementPrimary)
                        .with(farmerJwt(farmer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(primarySlot.getId().toString()))
                .andExpect(jsonPath("$.productId").value(product.getId().toString()))
                .andExpect(jsonPath("$.primary").value(true))
                .andExpect(jsonPath("$.sortOrder").value(0))
                .andExpect(jsonPath("$.storageProvider").value("CLOUDINARY"))
                .andExpect(jsonPath("$.imageUrl").value(org.hamcrest.Matchers.not(oldPrimaryUrl)));

        MockMultipartFile replacementSecondary = new MockMultipartFile(
                "file", "new-secondary.png", "image/png", VALID_PNG_BYTES);
        mockMvc.perform(multipart(HttpMethod.PUT, "/api/farmer/products/{id}/images/{imageId}",
                        product.getId(), secondarySlot.getId())
                        .file(replacementSecondary)
                        .with(farmerJwt(farmer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(secondarySlot.getId().toString()))
                .andExpect(jsonPath("$.primary").value(false))
                .andExpect(jsonPath("$.sortOrder").value(3))
                .andExpect(jsonPath("$.storageProvider").value("CLOUDINARY"));

        List<ProductImage> updated = productImageRepository.findByProductIdOrderBySortOrderAsc(product.getId());
        assertThat(updated).hasSize(5);
        assertThat(updated.get(0).getStorageKey()).isNotEqualTo(oldPrimaryKey);
        assertThat(updated.get(3).getStorageKey()).isNotEqualTo(oldSecondaryKey);

        assertThat(destroyBodies).hasSize(2);
        assertThat(URLDecoder.decode(destroyBodies.get(0), StandardCharsets.UTF_8))
                .contains("invalidate=true")
                .contains("public_id=" + oldPrimaryKey);
        assertThat(URLDecoder.decode(destroyBodies.get(1), StandardCharsets.UTF_8))
                .contains("invalidate=true")
                .contains("public_id=" + oldSecondaryKey);
    }

    @Test
    void replaceImage_uploadFailureAndCleanupFailure_behaveSafely() throws Exception {
        MockMultipartFile initialFile = new MockMultipartFile("file", "init.png", "image/png", VALID_PNG_BYTES);
        mockMvc.perform(multipart("/api/farmer/products/{id}/images", product.getId())
                        .file(initialFile)
                        .with(farmerJwt(farmer)))
                .andExpect(status().isCreated());

        ProductImage existing = productImageRepository.findByProductIdOrderBySortOrderAsc(product.getId()).getFirst();
        String originalKey = existing.getStorageKey();
        String originalUrl = existing.getImageUrl();

        // 1. Cloudinary upload failure leaves DB and original asset untouched
        uploadStatus.set(500);
        MockMultipartFile replacement = new MockMultipartFile("file", "fail.png", "image/png", VALID_PNG_BYTES);
        mockMvc.perform(multipart(HttpMethod.PUT, "/api/farmer/products/{id}/images/{imageId}",
                        product.getId(), existing.getId())
                        .file(replacement)
                        .with(farmerJwt(farmer)))
                .andExpect(status().isBadGateway());

        ProductImage afterUploadFail = productImageRepository.findByIdAndProductId(existing.getId(), product.getId()).orElseThrow();
        assertThat(afterUploadFail.getStorageKey()).isEqualTo(originalKey);
        assertThat(afterUploadFail.getImageUrl()).isEqualTo(originalUrl);
        assertThat(destroyBodies).isEmpty();

        // 2. Post-commit old asset cleanup failure does not roll back the committed replacement
        uploadStatus.set(200);
        destroyStatus.set(500);
        mockMvc.perform(multipart(HttpMethod.PUT, "/api/farmer/products/{id}/images/{imageId}",
                        product.getId(), existing.getId())
                        .file(replacement)
                        .with(farmerJwt(farmer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.imageUrl").value(org.hamcrest.Matchers.not(originalUrl)));

        ProductImage afterCommitted = productImageRepository.findByIdAndProductId(existing.getId(), product.getId()).orElseThrow();
        assertThat(afterCommitted.getStorageKey()).isNotEqualTo(originalKey);
        assertThat(destroyBodies).hasSize(1);
    }

    @Test
    void replaceImageRollback_compensatesNewAssetOnceWithoutDeletingOldAsset() throws Exception {
        MockMultipartFile initialFile = new MockMultipartFile("file", "orig.png", "image/png", VALID_PNG_BYTES);
        mockMvc.perform(multipart("/api/farmer/products/{id}/images", product.getId())
                        .file(initialFile)
                        .with(farmerJwt(farmer)))
                .andExpect(status().isCreated());

        ProductImage existing = productImageRepository.findByProductIdOrderBySortOrderAsc(product.getId()).getFirst();
        String originalKey = existing.getStorageKey();
        String originalUrl = existing.getImageUrl();
        uploadedPublicIds.clear();
        destroyBodies.clear();

        MockMultipartFile replacement = new MockMultipartFile("file", "rb.png", "image/png", VALID_PNG_BYTES);
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            productImageService.replace(farmer.getUser().getId(), product.getId(), existing.getId(), replacement);
            status.setRollbackOnly();
        });

        assertThat(uploadedPublicIds).hasSize(1);
        String newUploadedKey = uploadedPublicIds.getFirst();
        assertThat(destroyBodies).hasSize(1);
        String destroyed = URLDecoder.decode(destroyBodies.getFirst(), StandardCharsets.UTF_8);
        assertThat(destroyed).contains("public_id=" + newUploadedKey);
        assertThat(destroyed).doesNotContain(originalKey);

        ProductImage afterRollback = productImageRepository.findByIdAndProductId(existing.getId(), product.getId()).orElseThrow();
        assertThat(afterRollback.getStorageKey()).isEqualTo(originalKey);
        assertThat(afterRollback.getImageUrl()).isEqualTo(originalUrl);
    }

    @Test
    void replaceLegacyLocalImage_whileCloudinaryActive_transitionsToCloudinaryAndDeletesOldLocalFile()
            throws Exception {
        String legacyFilename = UUID.randomUUID() + ".png";
        Path legacyFile = tempLegacyDir.resolve(legacyFilename);
        Files.write(legacyFile, VALID_PNG_BYTES);

        ProductImage legacy = new ProductImage();
        legacy.setProduct(product);
        legacy.setImageUrl("/api/product-images/" + legacyFilename);
        legacy.setStorageProvider(ImageStorageProvider.LOCAL);
        legacy.setStorageKey(legacyFilename);
        legacy.setPrimaryImage(true);
        legacy.setSortOrder(0);
        legacy = productImageRepository.saveAndFlush(legacy);

        MockMultipartFile replacement = new MockMultipartFile("file", "cloud.png", "image/png", VALID_PNG_BYTES);
        mockMvc.perform(multipart(HttpMethod.PUT, "/api/farmer/products/{id}/images/{imageId}",
                        product.getId(), legacy.getId())
                        .file(replacement)
                        .with(farmerJwt(farmer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.storageProvider").value("CLOUDINARY"))
                .andExpect(jsonPath("$.primary").value(true));

        assertThat(Files.exists(legacyFile)).isFalse();
        assertThat(destroyBodies).isEmpty();
    }

    @Test
    void concurrentReplacementsAndConcurrentDelete_preserveConsistencyWithoutOrphans() throws Exception {
        MockMultipartFile initialFile = new MockMultipartFile("file", "race.png", "image/png", VALID_PNG_BYTES);
        mockMvc.perform(multipart("/api/farmer/products/{id}/images", product.getId())
                        .file(initialFile)
                        .with(farmerJwt(farmer)))
                .andExpect(status().isCreated());

        ProductImage slot = productImageRepository.findByProductIdOrderBySortOrderAsc(product.getId()).getFirst();
        String asset0 = slot.getStorageKey();
        uploadedPublicIds.clear();
        destroyBodies.clear();

        // Part A: Two simultaneous replacements serialize under Product PESSIMISTIC_WRITE lock
        uploadBarrier.set(new CyclicBarrier(2));
        CountDownLatch replaceLatch = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<Throwable> f1 = pool.submit(() -> runConcurrentReplace(replaceLatch, slot.getId(), initialFile));
            Future<Throwable> f2 = pool.submit(() -> runConcurrentReplace(replaceLatch, slot.getId(), initialFile));
            replaceLatch.countDown();

            assertThat(f1.get(15, TimeUnit.SECONDS)).isNull();
            assertThat(f2.get(15, TimeUnit.SECONDS)).isNull();
        } finally {
            uploadBarrier.set(null);
            pool.shutdownNow();
        }

        ProductImage afterConcurrentReplace = productImageRepository
                .findByIdAndProductId(slot.getId(), product.getId()).orElseThrow();
        String winningKey = afterConcurrentReplace.getStorageKey();
        assertThat(uploadedPublicIds).hasSize(2);
        assertThat(destroyBodies).hasSize(2);
        List<String> destroyedKeys = destroyBodies.stream()
                .map(b -> URLDecoder.decode(b, StandardCharsets.UTF_8))
                .toList();
        assertThat(destroyedKeys.stream().anyMatch(b -> b.contains("public_id=" + asset0))).isTrue();
        assertThat(destroyedKeys.stream().noneMatch(b -> b.contains("public_id=" + winningKey))).isTrue();

        // Part B: Replace passes pre-check and uploads to Cloudinary, then loses race against concurrent delete ->
        // throws 404 and compensates (destroys) the newly uploaded Cloudinary asset without leaving orphans.
        uploadedPublicIds.clear();
        destroyBodies.clear();
        CountDownLatch uploadArrived = new CountDownLatch(1);
        uploadStartedLatch.set(uploadArrived);
        uploadBarrier.set(new CyclicBarrier(2));

        ExecutorService single = Executors.newSingleThreadExecutor();
        try {
            Future<Throwable> replaceFuture = single.submit(() -> {
                try {
                    productImageService.replace(farmer.getUser().getId(), product.getId(), slot.getId(), initialFile);
                    return null;
                } catch (Throwable ex) {
                    return ex;
                }
            });
            assertThat(uploadArrived.await(5, TimeUnit.SECONDS)).isTrue();
            productImageService.delete(farmer.getUser().getId(), product.getId(), slot.getId());
            uploadBarrier.get().await(5, TimeUnit.SECONDS);

            Throwable raceError = replaceFuture.get(15, TimeUnit.SECONDS);
            assertThat(raceError)
                    .isInstanceOf(ResourceNotFoundException.class)
                    .hasMessage("Product image not found");
        } finally {
            uploadBarrier.set(null);
            uploadStartedLatch.set(null);
            single.shutdownNow();
        }

        assertThat(productImageRepository.countByProductId(product.getId())).isZero();
        assertThat(uploadedPublicIds).hasSize(1);
        assertThat(destroyBodies).hasSize(2);
        List<String> partBDestroyed = destroyBodies.stream()
                .map(b -> URLDecoder.decode(b, StandardCharsets.UTF_8))
                .toList();
        assertThat(partBDestroyed.stream().anyMatch(b -> b.contains("public_id=" + winningKey))).isTrue();
        assertThat(partBDestroyed.stream().anyMatch(b -> b.contains("public_id=" + uploadedPublicIds.getFirst()))).isTrue();
    }

    private Throwable runConcurrentReplace(CountDownLatch startLatch, UUID imageId, MockMultipartFile file) {
        try {
            startLatch.await();
            productImageService.replace(farmer.getUser().getId(), product.getId(), imageId, file);
            return null;
        } catch (Throwable ex) {
            return ex;
        }
    }

    private Throwable runConcurrentUpload(CountDownLatch startLatch, MockMultipartFile file) {
        try {
            startLatch.await();
            productImageService.upload(farmer.getUser().getId(), product.getId(), file, false);
            return null;
        } catch (Throwable ex) {
            return ex;
        }
    }

    private JwtRequestPostProcessor farmerJwt(FarmerProfile profile) {
        return jwt()
                .jwt(builder -> builder.subject(profile.getUser().getId().toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_FARMER"));
    }
}
