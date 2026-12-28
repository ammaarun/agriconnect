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
import com.agriconnect.backend.repository.CategoryRepository;
import com.agriconnect.backend.repository.FarmerProfileRepository;
import com.agriconnect.backend.repository.ProductImageRepository;
import com.agriconnect.backend.repository.ProductRepository;
import com.agriconnect.backend.repository.UserRepository;
import com.agriconnect.backend.support.ImageTestFixtures;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ProductImageApiTests {

    @TempDir
    static Path tempUploadDir;

    @DynamicPropertySource
    static void overrideStorageDir(DynamicPropertyRegistry registry) {
        registry.add("app.storage.product-images-dir", () -> tempUploadDir.toAbsolutePath().toString());
    }

    @Autowired
    private MockMvc mockMvc;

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

    private FarmerProfile ownerFarmer;
    private FarmerProfile otherFarmer;
    private Product product;
    private Product deletedProduct;

    private static final byte[] VALID_PNG_BYTES = ImageTestFixtures.validPngBytes();
    private static final byte[] VALID_JPEG_BYTES = ImageTestFixtures.validJpegBytes();

    @BeforeEach
    void setUp() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        ownerFarmer = createFarmer("phase7.owner." + suffix + "@test.local", "Phase7 Owner Farm");
        otherFarmer = createFarmer("phase7.other." + suffix + "@test.local", "Phase7 Other Farm");

        Category category = new Category();
        category.setName("Phase7 Fruits " + suffix);
        category.setSlug("phase7-fruits-" + suffix);
        category.setActive(true);
        category = categoryRepository.saveAndFlush(category);
        createdCategoryIds.add(category.getId());

        product = createProduct(ownerFarmer, category, "Phase7 Alphonso Mango", true);
        deletedProduct = createProduct(ownerFarmer, category, "Phase7 Deleted Mango", false);
    }

    @AfterEach
    void tearDown() {
        for (UUID productId : createdProductIds) {
            productImageRepository.deleteAll(productImageRepository.findByProductIdOrderBySortOrderAsc(productId));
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
    void uploadAndServeImage_validPng_storesSafelyAndServesPublicly() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "../../evil-name.png", "image/png", VALID_PNG_BYTES);

        MvcResult result = mockMvc.perform(multipart("/api/farmer/products/{id}/images", product.getId())
                        .file(file)
                        .with(farmerJwt(ownerFarmer)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.productId").value(product.getId().toString()))
                .andExpect(jsonPath("$.primary").value(true))
                .andExpect(jsonPath("$.sortOrder").value(0))
                .andExpect(jsonPath("$.storageProvider").value("LOCAL"))
                .andReturn();

        List<ProductImage> saved = productImageRepository.findByProductIdOrderBySortOrderAsc(product.getId());
        assertThat(saved).hasSize(1);
        String imageUrl = saved.getFirst().getImageUrl();
        assertThat(imageUrl).startsWith("/api/product-images/").endsWith(".png");
        assertThat(imageUrl).doesNotContain("evil-name");

        String storedFilename = imageUrl.substring("/api/product-images/".length());
        assertThat(saved.getFirst().getStorageProvider()).isEqualTo(ImageStorageProvider.LOCAL);
        assertThat(saved.getFirst().getStorageKey()).isEqualTo(storedFilename);
        assertThat(Files.exists(tempUploadDir.resolve(storedFilename))).isTrue();

        // Public serving works without authentication and returns nosniff + exact bytes
        mockMvc.perform(get(imageUrl))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(content().bytes(VALID_PNG_BYTES));

        assertThat(result.getResponse().getContentAsString()).contains(imageUrl);
    }

    @Test
    void uploadImage_invalidTypeSpoofedMagicBytesEmptyOrOversized_rejected() throws Exception {
        MockMultipartFile spoofed = new MockMultipartFile(
                "file", "fake.jpg", "image/jpeg", "not-actually-a-jpeg".getBytes());
        mockMvc.perform(multipart("/api/farmer/products/{id}/images", product.getId())
                        .file(spoofed)
                        .with(farmerJwt(ownerFarmer)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("File content does not match a valid JPEG, PNG, or WebP image"));

        MockMultipartFile svg = new MockMultipartFile(
                "file", "xss.svg", "image/svg+xml", "<svg/>".getBytes());
        mockMvc.perform(multipart("/api/farmer/products/{id}/images", product.getId())
                        .file(svg)
                        .with(farmerJwt(ownerFarmer)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Only JPEG, PNG, and WebP images are allowed"));

        MockMultipartFile empty = new MockMultipartFile(
                "file", "empty.png", "image/png", new byte[0]);
        mockMvc.perform(multipart("/api/farmer/products/{id}/images", product.getId())
                        .file(empty)
                        .with(farmerJwt(ownerFarmer)))
                .andExpect(status().isBadRequest());

        byte[] overLimit = new byte[(5 * 1024 * 1024) + 10];
        System.arraycopy(VALID_PNG_BYTES, 0, overLimit, 0, VALID_PNG_BYTES.length);
        MockMultipartFile oversized = new MockMultipartFile(
                "file", "huge.png", "image/png", overLimit);
        mockMvc.perform(multipart("/api/farmer/products/{id}/images", product.getId())
                        .file(oversized)
                        .with(farmerJwt(ownerFarmer)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("File size exceeds the 5 MB limit"));

        assertThat(productImageRepository.countByProductId(product.getId())).isZero();
    }

    @Test
    void uploadListSetPrimaryDelete_nonOwnerOrUnauth_forbiddenOrUnauthorized() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "mango.jpg", "image/jpeg", VALID_JPEG_BYTES);

        mockMvc.perform(multipart("/api/farmer/products/{id}/images", product.getId())
                        .file(file))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(multipart("/api/farmer/products/{id}/images", product.getId())
                        .file(file)
                        .with(farmerJwt(otherFarmer)))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/farmer/products/{id}/images", product.getId())
                        .with(farmerJwt(otherFarmer)))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/farmer/products/{id}/images/{imageId}/primary",
                        product.getId(), UUID.randomUUID())
                        .with(farmerJwt(otherFarmer)))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/farmer/products/{id}/images/{imageId}",
                        product.getId(), UUID.randomUUID())
                        .with(farmerJwt(otherFarmer)))
                .andExpect(status().isForbidden());
    }

    @Test
    void uploadImage_deletedProductOrExceedingMaxCount_rejected() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "mango.jpg", "image/jpeg", VALID_JPEG_BYTES);

        mockMvc.perform(multipart("/api/farmer/products/{id}/images", deletedProduct.getId())
                        .file(file)
                        .with(farmerJwt(ownerFarmer)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Cannot upload images for a deleted product"));

        for (int i = 0; i < 5; i++) {
            mockMvc.perform(multipart("/api/farmer/products/{id}/images", product.getId())
                            .file(file)
                            .with(farmerJwt(ownerFarmer)))
                    .andExpect(status().isCreated());
        }

        mockMvc.perform(multipart("/api/farmer/products/{id}/images", product.getId())
                        .file(file)
                        .with(farmerJwt(ownerFarmer)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("A product can have at most 5 images"));
    }

    @Test
    void setPrimaryAndDeleteImage_promotesNextPrimaryAndDeletesFileFromDisk() throws Exception {
        MockMultipartFile png = new MockMultipartFile("file", "first.png", "image/png", VALID_PNG_BYTES);
        MockMultipartFile jpg = new MockMultipartFile("file", "second.jpg", "image/jpeg", VALID_JPEG_BYTES);

        mockMvc.perform(multipart("/api/farmer/products/{id}/images", product.getId())
                        .file(png)
                        .with(farmerJwt(ownerFarmer)))
                .andExpect(status().isCreated());

        mockMvc.perform(multipart("/api/farmer/products/{id}/images", product.getId())
                        .file(jpg)
                        .with(farmerJwt(ownerFarmer)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.primary").value(false));

        List<ProductImage> images = productImageRepository.findByProductIdOrderBySortOrderAsc(product.getId());
        assertThat(images).hasSize(2);
        ProductImage first = images.get(0);
        ProductImage second = images.get(1);

        mockMvc.perform(patch("/api/farmer/products/{id}/images/{imageId}/primary",
                        product.getId(), second.getId())
                        .with(farmerJwt(ownerFarmer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.primary").value(true));

        String secondFilename = second.getImageUrl().substring("/api/product-images/".length());
        assertThat(Files.exists(tempUploadDir.resolve(secondFilename))).isTrue();

        mockMvc.perform(delete("/api/farmer/products/{id}/images/{imageId}",
                        product.getId(), second.getId())
                        .with(farmerJwt(ownerFarmer)))
                .andExpect(status().isNoContent());

        assertThat(Files.exists(tempUploadDir.resolve(secondFilename))).isFalse();

        List<ProductImage> remaining = productImageRepository.findByProductIdOrderBySortOrderAsc(product.getId());
        assertThat(remaining).hasSize(1);
        assertThat(remaining.getFirst().getId()).isEqualTo(first.getId());
        assertThat(remaining.getFirst().isPrimaryImage()).isTrue();
    }

    @Test
    void serveImage_invalidFilenameOrMissing_returnsNotFound() throws Exception {
        mockMvc.perform(get("/api/product-images/application.properties"))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/product-images/{name}", UUID.randomUUID() + ".png"))
                .andExpect(status().isNotFound());
    }

    private JwtRequestPostProcessor farmerJwt(FarmerProfile farmer) {
        return jwt()
                .jwt(builder -> builder.subject(farmer.getUser().getId().toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_FARMER"));
    }

    private FarmerProfile createFarmer(String email, String farmName) {
        User user = new User();
        user.setEmail(email);
        user.setPasswordHash("hashed-placeholder");
        user.setFullName("Phase7 Farmer");
        user.setPhone("9876543210");
        user.setRole(Role.FARMER);
        user = userRepository.saveAndFlush(user);
        createdUserIds.add(user.getId());

        FarmerProfile profile = new FarmerProfile();
        profile.setUser(user);
        profile.setFarmName(farmName);
        profile.setCity("Ratnagiri");
        profile.setState("Maharashtra");
        profile.setApprovalStatus(ApprovalStatus.APPROVED);
        profile = farmerProfileRepository.saveAndFlush(profile);
        createdFarmerIds.add(profile.getId());
        return profile;
    }

    private Product createProduct(FarmerProfile farmer, Category category, String name, boolean active) {
        Product p = new Product();
        p.setFarmer(farmer);
        p.setCategory(category);
        p.setName(name);
        p.setPrice(new BigDecimal("250.00"));
        p.setUnit(MeasurementUnit.KG);
        p.setAvailableQuantity(new BigDecimal("25.00"));
        p.setFarmingType(FarmingType.ORGANIC);
        p.setActive(active);
        p = productRepository.saveAndFlush(p);
        createdProductIds.add(p.getId());
        return p;
    }
}
