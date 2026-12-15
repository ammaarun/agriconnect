package com.agriconnect.backend.controller;

import com.agriconnect.backend.entity.Category;
import com.agriconnect.backend.entity.FarmerProfile;
import com.agriconnect.backend.entity.Product;
import com.agriconnect.backend.entity.User;
import com.agriconnect.backend.enums.ApprovalStatus;
import com.agriconnect.backend.enums.FarmingType;
import com.agriconnect.backend.enums.MeasurementUnit;
import com.agriconnect.backend.enums.Role;
import com.agriconnect.backend.repository.CategoryRepository;
import com.agriconnect.backend.repository.FarmerProfileRepository;
import com.agriconnect.backend.repository.InventoryTransactionRepository;
import com.agriconnect.backend.repository.ProductRepository;
import com.agriconnect.backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ProductApiTests {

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
    private InventoryTransactionRepository inventoryTransactionRepository;

    private FarmerProfile approvedFarmer;
    private FarmerProfile otherApprovedFarmer;
    private FarmerProfile pendingFarmer;
    private Category activeCategory;
    private Category dairyCategory;
    private Category inactiveCategory;

    @BeforeEach
    void setUp() {
        approvedFarmer = createFarmer("phase6b.approved@test.local", "Green Valley Farm", ApprovalStatus.APPROVED);
        otherApprovedFarmer = createFarmer("phase6b.other@test.local", "Sunrise Orchards", ApprovalStatus.APPROVED);
        pendingFarmer = createFarmer("phase6b.pending@test.local", "Pending Acres", ApprovalStatus.PENDING);

        activeCategory = createCategory("Phase6B Grains", "phase6b-grains", true);
        dairyCategory = createCategory("Phase6B Dairy", "phase6b-dairy", true);
        inactiveCategory = createCategory("Phase6B Archived", "phase6b-archived", false);
    }

    @Test
    void createProduct_pendingFarmer_returnsConflict() throws Exception {
        String body = """
                {
                  "categoryId": "%s",
                  "name": "Organic Wheat",
                  "price": 55.00,
                  "unit": "KG",
                  "availableQuantity": 20.00
                }
                """.formatted(activeCategory.getId());

        mockMvc.perform(post("/api/farmer/products")
                        .with(farmerJwt(pendingFarmer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Only approved farmers can create products"));
    }

    @Test
    void createProduct_approvedFarmer_createsPendingProductAndInitialInventory() throws Exception {
        String body = """
                {
                  "categoryId": "%s",
                  "name": "Heirloom Wheat",
                  "description": "Stone-ground ready wheat",
                  "price": 65.50,
                  "unit": "KG",
                  "availableQuantity": 50.00,
                  "harvestDate": "2026-12-01",
                  "farmingType": "ORGANIC",
                  "location": "Nashik, Maharashtra"
                }
                """.formatted(activeCategory.getId());

        mockMvc.perform(post("/api/farmer/products")
                        .with(farmerJwt(approvedFarmer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Heirloom Wheat"))
                .andExpect(jsonPath("$.approvalStatus").value("PENDING"))
                .andExpect(jsonPath("$.organicVerified").value(false))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.availableQuantity").value(50.00));

        Product saved = productRepository.findAll().stream()
                .filter(p -> "Heirloom Wheat".equals(p.getName()))
                .findFirst()
                .orElseThrow();

        var history = inventoryTransactionRepository
                .findByProductIdOrderByCreatedAtDesc(saved.getId(), PageRequest.of(0, 10));
        assertThat(history.getTotalElements()).isEqualTo(1);
        assertThat(history.getContent().getFirst().getType().name()).isEqualTo("INITIAL");
    }

    @Test
    void createProduct_invalidPriceOrNegativeStock_returnsBadRequest() throws Exception {
        String body = """
                {
                  "categoryId": "%s",
                  "name": "Invalid Price Item",
                  "price": 0.00,
                  "unit": "KG",
                  "availableQuantity": -5.00
                }
                """.formatted(activeCategory.getId());

        mockMvc.perform(post("/api/farmer/products")
                        .with(farmerJwt(approvedFarmer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors.price").exists())
                .andExpect(jsonPath("$.fieldErrors.availableQuantity").exists());
    }

    @Test
    void createProduct_inactiveCategory_returnsConflict() throws Exception {
        String body = """
                {
                  "categoryId": "%s",
                  "name": "Inactive Cat Product",
                  "price": 40.00,
                  "unit": "KG",
                  "availableQuantity": 10.00
                }
                """.formatted(inactiveCategory.getId());

        mockMvc.perform(post("/api/farmer/products")
                        .with(farmerJwt(approvedFarmer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Selected category is not active"));
    }

    @Test
    void createProduct_perishableWithoutExpiryOrExpiryBeforeHarvest_returnsBadRequest() throws Exception {
        String missingExpiryBody = """
                {
                  "categoryId": "%s",
                  "name": "Fresh A2 Milk",
                  "price": 80.00,
                  "unit": "LITRE",
                  "availableQuantity": 15.00,
                  "harvestDate": "2026-12-10"
                }
                """.formatted(dairyCategory.getId());

        mockMvc.perform(post("/api/farmer/products")
                        .with(farmerJwt(approvedFarmer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(missingExpiryBody))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Expiry date is required for perishable categories"));

        String invertedDatesBody = """
                {
                  "categoryId": "%s",
                  "name": "Fresh A2 Milk",
                  "price": 80.00,
                  "unit": "LITRE",
                  "availableQuantity": 15.00,
                  "harvestDate": "2026-12-10",
                  "expiryDate": "2026-12-08"
                }
                """.formatted(dairyCategory.getId());

        mockMvc.perform(post("/api/farmer/products")
                        .with(farmerJwt(approvedFarmer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invertedDatesBody))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Expiry date cannot be before harvest date"));
    }

    @Test
    void farmerOwnership_cannotReadUpdateDeleteOrRestockAnotherFarmersProduct() throws Exception {
        Product product = createProduct(approvedFarmer, activeCategory, "Farmer A Rice",
                new BigDecimal("120.00"), new BigDecimal("30.00"), FarmingType.ORGANIC, ApprovalStatus.PENDING);

        mockMvc.perform(get("/api/farmer/products/{id}", product.getId())
                        .with(farmerJwt(otherApprovedFarmer)))
                .andExpect(status().isForbidden());

        String updateBody = """
                {
                  "categoryId": "%s",
                  "name": "Hijacked Rice",
                  "price": 10.00,
                  "unit": "KG"
                }
                """.formatted(activeCategory.getId());

        mockMvc.perform(put("/api/farmer/products/{id}", product.getId())
                        .with(farmerJwt(otherApprovedFarmer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/farmer/products/{id}", product.getId())
                        .with(farmerJwt(otherApprovedFarmer)))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/farmer/products/{id}/stock", product.getId())
                        .with(farmerJwt(otherApprovedFarmer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"RESTOCK\",\"quantityChange\":5}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void farmerListUpdateSoftDeleteAndStock_flowWorksCorrectly() throws Exception {
        Product rejected = createProduct(approvedFarmer, activeCategory, "Rejected Millet",
                new BigDecimal("90.00"), new BigDecimal("10.00"), FarmingType.ORGANIC, ApprovalStatus.REJECTED);
        rejected.setRejectionReason("Missing details");
        productRepository.saveAndFlush(rejected);

        mockMvc.perform(get("/api/farmer/products")
                        .with(farmerJwt(approvedFarmer))
                        .param("sortBy", "price")
                        .param("sortDir", "asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].name", hasItem("Rejected Millet")));

        // Rejected product returns to PENDING on update
        String updateBody = """
                {
                  "categoryId": "%s",
                  "name": "Updated Millet",
                  "description": "Cleaned and packed",
                  "price": 95.00,
                  "unit": "KG",
                  "farmingType": "CONVENTIONAL"
                }
                """.formatted(activeCategory.getId());

        mockMvc.perform(put("/api/farmer/products/{id}", rejected.getId())
                        .with(farmerJwt(approvedFarmer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Updated Millet"))
                .andExpect(jsonPath("$.approvalStatus").value("PENDING"))
                .andExpect(jsonPath("$.rejectionReason").doesNotExist())
                .andExpect(jsonPath("$.organicVerified").value(false));

        // Restock (+15 -> 25) and negative adjustment (-5 -> 20)
        mockMvc.perform(patch("/api/farmer/products/{id}/stock", rejected.getId())
                        .with(farmerJwt(approvedFarmer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"RESTOCK\",\"quantityChange\":15.00,\"note\":\"New harvest\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.availableQuantity").value(25.00));

        mockMvc.perform(patch("/api/farmer/products/{id}/stock", rejected.getId())
                        .with(farmerJwt(approvedFarmer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"ADJUSTMENT\",\"quantityChange\":-5.00,\"note\":\"Damaged bag\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.availableQuantity").value(20.00));

        // Reject negative total stock or SALE type from farmer
        mockMvc.perform(patch("/api/farmer/products/{id}/stock", rejected.getId())
                        .with(farmerJwt(approvedFarmer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"ADJUSTMENT\",\"quantityChange\":-50.00}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Stock cannot become negative"));

        mockMvc.perform(patch("/api/farmer/products/{id}/stock", rejected.getId())
                        .with(farmerJwt(approvedFarmer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"SALE\",\"quantityChange\":-1.00}"))
                .andExpect(status().isBadRequest());

        // Inventory history reflects both stock entries
        mockMvc.perform(get("/api/farmer/products/{id}/inventory", rejected.getId())
                        .with(farmerJwt(approvedFarmer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));

        // Soft delete keeps record in DB with active = false
        mockMvc.perform(delete("/api/farmer/products/{id}", rejected.getId())
                        .with(farmerJwt(approvedFarmer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        assertThat(productRepository.findById(rejected.getId())).isPresent();
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void adminProductReview_approveRejectAndOrganicVerification() throws Exception {
        Product organic = createProduct(approvedFarmer, activeCategory, "Organic Honey",
                new BigDecimal("450.00"), new BigDecimal("12.00"), FarmingType.ORGANIC, ApprovalStatus.PENDING);
        Product conventional = createProduct(approvedFarmer, activeCategory, "Regular Wheat",
                new BigDecimal("45.00"), new BigDecimal("100.00"), FarmingType.CONVENTIONAL, ApprovalStatus.PENDING);

        // Admin list + detail
        mockMvc.perform(get("/api/admin/products").param("status", "PENDING"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].name", hasItem("Organic Honey")));

        mockMvc.perform(get("/api/admin/products/{id}", organic.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.farmName").value("Green Valley Farm"));

        // Conventional product cannot be organic-verified
        mockMvc.perform(patch("/api/admin/products/{id}/approve", conventional.getId())
                        .param("organicVerified", "true"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Only organic products can be organic-verified"));

        // Organic product approved with organicVerified = true
        mockMvc.perform(patch("/api/admin/products/{id}/approve", organic.getId())
                        .param("organicVerified", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approvalStatus").value("APPROVED"))
                .andExpect(jsonPath("$.organicVerified").value(true));

        // Reject conventional product
        mockMvc.perform(patch("/api/admin/products/{id}/reject", conventional.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Price formatting unclear\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approvalStatus").value("REJECTED"))
                .andExpect(jsonPath("$.rejectionReason").value("Price formatting unclear"))
                .andExpect(jsonPath("$.organicVerified").value(false));
    }

    @Test
    void roleAccess_farmerCannotCallAdminProductEndpoints_andUnauthRejected() throws Exception {
        mockMvc.perform(get("/api/admin/products"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/farmer/products"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/admin/products")
                        .with(farmerJwt(approvedFarmer)))
                .andExpect(status().isForbidden());
    }

    private JwtRequestPostProcessor farmerJwt(FarmerProfile farmer) {
        return jwt()
                .jwt(builder -> builder.subject(farmer.getUser().getId().toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_FARMER"));
    }

    private FarmerProfile createFarmer(String email, String farmName, ApprovalStatus status) {
        User user = new User();
        user.setEmail(email);
        user.setPasswordHash("hashed-placeholder");
        user.setFullName("Test Farmer");
        user.setPhone("9876543210");
        user.setRole(Role.FARMER);
        user = userRepository.saveAndFlush(user);

        FarmerProfile profile = new FarmerProfile();
        profile.setUser(user);
        profile.setFarmName(farmName);
        profile.setCity("Pune");
        profile.setState("Maharashtra");
        profile.setApprovalStatus(status);
        return farmerProfileRepository.saveAndFlush(profile);
    }

    private Category createCategory(String name, String slug, boolean active) {
        Category category = new Category();
        category.setName(name);
        category.setSlug(slug);
        category.setActive(active);
        return categoryRepository.saveAndFlush(category);
    }

    private Product createProduct(FarmerProfile farmer, Category category, String name,
                                  BigDecimal price, BigDecimal qty,
                                  FarmingType farmingType, ApprovalStatus status) {
        Product product = new Product();
        product.setFarmer(farmer);
        product.setCategory(category);
        product.setName(name);
        product.setPrice(price);
        product.setUnit(MeasurementUnit.KG);
        product.setAvailableQuantity(qty);
        product.setFarmingType(farmingType);
        product.setApprovalStatus(status);
        product.setHarvestDate(LocalDate.of(2026, 12, 1));
        return productRepository.saveAndFlush(product);
    }
}
