package com.agriconnect.backend.controller;

import com.agriconnect.backend.entity.Category;
import com.agriconnect.backend.entity.FarmerProfile;
import com.agriconnect.backend.entity.Product;
import com.agriconnect.backend.entity.ProductImage;
import com.agriconnect.backend.entity.User;
import com.agriconnect.backend.enums.AccountStatus;
import com.agriconnect.backend.enums.ApprovalStatus;
import com.agriconnect.backend.enums.FarmingType;
import com.agriconnect.backend.enums.MeasurementUnit;
import com.agriconnect.backend.enums.Role;
import com.agriconnect.backend.repository.CategoryRepository;
import com.agriconnect.backend.repository.FarmerProfileRepository;
import com.agriconnect.backend.repository.ProductImageRepository;
import com.agriconnect.backend.repository.ProductRepository;
import com.agriconnect.backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class PublicProductApiTests {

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

    private Category fruits;
    private Category grains;
    private Category inactiveCategory;

    private Product inStockMango;
    private Product lowStockMillet;
    private Product outOfStockRice;
    private Product pendingProduct;
    private Product deletedProduct;
    private Product inactiveCatProduct;
    private Product blockedFarmerProduct;

    @BeforeEach
    void setUp() {
        FarmerProfile approvedFarmer = createFarmer(
                "phase9.farmer@test.local", "Sahyadri Farms", ApprovalStatus.APPROVED, AccountStatus.ACTIVE);
        FarmerProfile blockedFarmer = createFarmer(
                "phase9.blocked@test.local", "Blocked Farms", ApprovalStatus.APPROVED, AccountStatus.BLOCKED);

        fruits = createCategory("Phase9 Fruits", "phase9-fruits", true);
        grains = createCategory("Phase9 Grains", "phase9-grains", true);
        inactiveCategory = createCategory("Phase9 Hidden", "phase9-hidden", false);

        inStockMango = createProduct(approvedFarmer, fruits, "Alphonso Mango",
                "Sweet Ratnagiri Alphonso harvest", new BigDecimal("350.00"),
                new BigDecimal("25.00"), FarmingType.ORGANIC, ApprovalStatus.APPROVED, true);
        attachImage(inStockMango, "/api/product-images/00000000-0000-0000-0000-000000000001.jpg", true, 0);

        lowStockMillet = createProduct(approvedFarmer, grains, "Foxtail Millet",
                "Unpolished dry-land millet", new BigDecimal("120.00"),
                new BigDecimal("3.00"), FarmingType.ORGANIC, ApprovalStatus.APPROVED, true);

        outOfStockRice = createProduct(approvedFarmer, grains, "Indrayani Rice",
                "Aromatic local rice", new BigDecimal("95.00"),
                BigDecimal.ZERO, FarmingType.CONVENTIONAL, ApprovalStatus.APPROVED, true);

        pendingProduct = createProduct(approvedFarmer, fruits, "Pending Papaya",
                "Awaiting admin check", new BigDecimal("60.00"),
                new BigDecimal("10.00"), FarmingType.CONVENTIONAL, ApprovalStatus.PENDING, true);

        deletedProduct = createProduct(approvedFarmer, fruits, "Deleted Guava",
                "Soft deleted", new BigDecimal("50.00"),
                new BigDecimal("10.00"), FarmingType.CONVENTIONAL, ApprovalStatus.APPROVED, false);

        inactiveCatProduct = createProduct(approvedFarmer, inactiveCategory, "Hidden Spice",
                "Inactive category", new BigDecimal("200.00"),
                new BigDecimal("10.00"), FarmingType.ORGANIC, ApprovalStatus.APPROVED, true);

        blockedFarmerProduct = createProduct(blockedFarmer, fruits, "Blocked Farmer Apple",
                "Blocked user", new BigDecimal("180.00"),
                new BigDecimal("10.00"), FarmingType.CONVENTIONAL, ApprovalStatus.APPROVED, true);
    }

    @Test
    void browseProducts_returnsOnlyApprovedActiveVisibleProductsWithStockStatus() throws Exception {
        mockMvc.perform(get("/api/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].name", hasItem("Alphonso Mango")))
                .andExpect(jsonPath("$.content[*].name", hasItem("Foxtail Millet")))
                .andExpect(jsonPath("$.content[*].name", hasItem("Indrayani Rice")))
                .andExpect(jsonPath("$.content[*].name", not(hasItem("Pending Papaya"))))
                .andExpect(jsonPath("$.content[*].name", not(hasItem("Deleted Guava"))))
                .andExpect(jsonPath("$.content[*].name", not(hasItem("Hidden Spice"))))
                .andExpect(jsonPath("$.content[*].name", not(hasItem("Blocked Farmer Apple"))));

        // Stock status assertions
        mockMvc.perform(get("/api/products").param("search", "Alphonso"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].stockStatus").value("IN_STOCK"))
                .andExpect(jsonPath("$.content[0].primaryImageUrl")
                        .value("/api/product-images/00000000-0000-0000-0000-000000000001.jpg"));

        mockMvc.perform(get("/api/products").param("search", "Millet"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].stockStatus").value("LOW_STOCK"));

        mockMvc.perform(get("/api/products").param("search", "Indrayani"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].stockStatus").value("OUT_OF_STOCK"));
    }

    @Test
    void browseProducts_filtersByCategoryPriceFarmingTypeInStockAndSort() throws Exception {
        // Category slug + inStockOnly
        mockMvc.perform(get("/api/products")
                        .param("categorySlug", "phase9-grains")
                        .param("inStockOnly", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].name").value("Foxtail Millet"));

        // Price range + farmingType + sort ascending (resilient to existing catalog records)
        String filteredBody = mockMvc.perform(get("/api/products")
                        .param("minPrice", "100")
                        .param("maxPrice", "400")
                        .param("farmingType", "ORGANIC")
                        .param("size", "50")
                        .param("sortBy", "price")
                        .param("sortDir", "asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].name", hasItem("Foxtail Millet")))
                .andExpect(jsonPath("$.content[*].name", hasItem("Alphonso Mango")))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(filteredBody.indexOf("Foxtail Millet"))
                .isLessThan(filteredBody.indexOf("Alphonso Mango"));

        // Category ID filter
        mockMvc.perform(get("/api/products").param("categoryId", fruits.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].name").value("Alphonso Mango"));

        // Invalid price range and invalid sort field
        mockMvc.perform(get("/api/products")
                        .param("minPrice", "500")
                        .param("maxPrice", "100"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("minPrice cannot be greater than maxPrice"));

        mockMvc.perform(get("/api/products").param("sortBy", "unknownField"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void browseProducts_realTimeSearchSupportsPartialCaseInsensitiveCategoryAndValidation() throws Exception {
        // Partial + case-insensitive product name match
        mockMvc.perform(get("/api/products").param("search", "PhOnSo"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].name", hasItem("Alphonso Mango")));

        // Partial + case-insensitive description match
        mockMvc.perform(get("/api/products").param("search", "DRY-LAND"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].name", hasItem("Foxtail Millet")));

        // Case-insensitive category name match (word "Grains" is not in Millet/Rice name or description)
        mockMvc.perform(get("/api/products").param("search", "phase9 grains"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].name", hasItem("Foxtail Millet")))
                .andExpect(jsonPath("$.content[*].name", hasItem("Indrayani Rice")))
                .andExpect(jsonPath("$.content[*].name", not(hasItem("Alphonso Mango"))));

        // Whitespace-only query behaves like empty unfiltered browse
        mockMvc.perform(get("/api/products").param("search", "   "))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].name", hasItem("Alphonso Mango")))
                .andExpect(jsonPath("$.content[*].name", hasItem("Foxtail Millet")));

        // Zero matches returns empty page cleanly
        mockMvc.perform(get("/api/products").param("search", "no-such-harvest-xyz-999"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.content.length()").value(0));

        // Oversized query rejected with 400
        String tooLong = "a".repeat(121);
        mockMvc.perform(get("/api/products").param("search", tooLong))
                .andExpect(status().isBadRequest());
    }

    @Test
    void getProductDetails_approvedReturnsFarmerAndImages_unapprovedOrHiddenReturnsNotFound() throws Exception {
        mockMvc.perform(get("/api/products/{id}", inStockMango.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Alphonso Mango"))
                .andExpect(jsonPath("$.stockStatus").value("IN_STOCK"))
                .andExpect(jsonPath("$.category.slug").value("phase9-fruits"))
                .andExpect(jsonPath("$.farmer.farmName").value("Sahyadri Farms"))
                .andExpect(jsonPath("$.farmer.city").value("Ratnagiri"))
                .andExpect(jsonPath("$.farmer.email").doesNotExist())
                .andExpect(jsonPath("$.images.length()").value(1));

        // Unapproved, soft-deleted, inactive-category, blocked-farmer, and unknown products all return 404
        mockMvc.perform(get("/api/products/{id}", pendingProduct.getId())).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/products/{id}", deletedProduct.getId())).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/products/{id}", inactiveCatProduct.getId())).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/products/{id}", blockedFarmerProduct.getId())).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/products/{id}", UUID.randomUUID())).andExpect(status().isNotFound());
    }

    private FarmerProfile createFarmer(String email, String farmName,
                                       ApprovalStatus approvalStatus, AccountStatus accountStatus) {
        User user = new User();
        user.setEmail(email);
        user.setPasswordHash("hashed-placeholder");
        user.setFullName("Phase9 Grower");
        user.setPhone("9876543210");
        user.setRole(Role.FARMER);
        user.setStatus(accountStatus);
        user = userRepository.saveAndFlush(user);

        FarmerProfile profile = new FarmerProfile();
        profile.setUser(user);
        profile.setFarmName(farmName);
        profile.setFarmDescription("Direct-from-farm seasonal produce");
        profile.setCity("Ratnagiri");
        profile.setDistrict("Ratnagiri");
        profile.setState("Maharashtra");
        profile.setApprovalStatus(approvalStatus);
        return farmerProfileRepository.saveAndFlush(profile);
    }

    private Category createCategory(String name, String slug, boolean active) {
        Category category = new Category();
        category.setName(name);
        category.setSlug(slug);
        category.setActive(active);
        return categoryRepository.saveAndFlush(category);
    }

    private Product createProduct(FarmerProfile farmer, Category category, String name, String desc,
                                  BigDecimal price, BigDecimal qty, FarmingType farmingType,
                                  ApprovalStatus approvalStatus, boolean active) {
        Product p = new Product();
        p.setFarmer(farmer);
        p.setCategory(category);
        p.setName(name);
        p.setDescription(desc);
        p.setPrice(price);
        p.setUnit(MeasurementUnit.KG);
        p.setAvailableQuantity(qty);
        p.setFarmingType(farmingType);
        p.setApprovalStatus(approvalStatus);
        p.setActive(active);
        return productRepository.saveAndFlush(p);
    }

    private void attachImage(Product product, String url, boolean primary, int sortOrder) {
        ProductImage img = new ProductImage();
        img.setProduct(product);
        img.setImageUrl(url);
        img.setPrimaryImage(primary);
        img.setSortOrder(sortOrder);
        productImageRepository.saveAndFlush(img);
    }
}
