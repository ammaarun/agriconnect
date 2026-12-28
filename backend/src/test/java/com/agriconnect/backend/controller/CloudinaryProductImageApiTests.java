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
    private static final AtomicReference<CyclicBarrier> uploadBarrier = new AtomicReference<>();

    @TempDir
    static Path tempLegacyDir;

    @BeforeAll
    static void startMockCloudinary() throws Exception {
        mockCloudinaryServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        mockCloudinaryServer.createContext("/v1_1/test-cloud/image/upload", exchange -> {
            exchange.getRequestBody().readAllBytes();
            CyclicBarrier barrier = uploadBarrier.get();
            if (barrier != null) {
                try {
                    barrier.await(5, TimeUnit.SECONDS);
                } catch (Exception ignored) {
                    Thread.currentThread().interrupt();
                }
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
        uploadBarrier.set(null);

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
