package com.agriconnect.backend.controller;

import com.agriconnect.backend.entity.Category;
import com.agriconnect.backend.repository.CategoryRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CategoryApiTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CategoryRepository categoryRepository;

    // 1. Public category list
    @Test
    void publicCategoryList_returnsOnlyActiveCategories() throws Exception {
        Category inactive = new Category();
        inactive.setName("Test Inactive Hidden Category");
        inactive.setSlug("test-inactive-hidden-category");
        inactive.setActive(false);
        categoryRepository.saveAndFlush(inactive);

        mockMvc.perform(get("/api/categories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()", greaterThanOrEqualTo(10)))
                .andExpect(jsonPath("$[*].name", hasItem("Vegetables")))
                .andExpect(jsonPath("$[*].name", not(hasItem("Test Inactive Hidden Category"))));
    }

    // 2. Admin category list
    @Test
    @WithMockUser(roles = "ADMIN")
    void adminCategoryList_returnsAllCategoriesIncludingInactive() throws Exception {
        Category inactive = new Category();
        inactive.setName("Test Inactive Admin Visible");
        inactive.setSlug("test-inactive-admin-visible");
        inactive.setActive(false);
        categoryRepository.saveAndFlush(inactive);

        mockMvc.perform(get("/api/admin/categories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].name", hasItem("Vegetables")))
                .andExpect(jsonPath("$[*].name", hasItem("Test Inactive Admin Visible")));
    }

    // 3. Category creation
    @Test
    @WithMockUser(roles = "ADMIN")
    void createCategory_asAdmin_returnsCreatedWithSlug() throws Exception {
        String body = """
                {
                  "name": "Phase6A Fresh Herbs!",
                  "description": "Mint, coriander and basil",
                  "imageUrl": "https://example.com/herbs.jpg"
                }
                """;

        mockMvc.perform(post("/api/admin/categories")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.name").value("Phase6A Fresh Herbs!"))
                .andExpect(jsonPath("$.slug").value("phase6a-fresh-herbs"))
                .andExpect(jsonPath("$.description").value("Mint, coriander and basil"))
                .andExpect(jsonPath("$.imageUrl").value("https://example.com/herbs.jpg"))
                .andExpect(jsonPath("$.active").value(true));
    }

    // 4. Duplicate category (case-insensitive)
    @Test
    @WithMockUser(roles = "ADMIN")
    void createCategory_duplicateNameIgnoringCase_returnsConflict() throws Exception {
        String body = """
                {
                  "name": "vegetables",
                  "description": "Duplicate of seeded category"
                }
                """;

        mockMvc.perform(post("/api/admin/categories")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("A category with this name already exists"));
    }

    // 5. Invalid category name
    @Test
    @WithMockUser(roles = "ADMIN")
    void createCategory_invalidName_returnsBadRequest() throws Exception {
        String body = """
                {
                  "name": "!!!",
                  "description": "Symbols only should fail"
                }
                """;

        mockMvc.perform(post("/api/admin/categories")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors.name").exists());
    }

    // 6. Invalid image URL
    @Test
    @WithMockUser(roles = "ADMIN")
    void createCategory_invalidImageUrl_returnsBadRequest() throws Exception {
        String body = """
                {
                  "name": "Phase6A Organic Oils",
                  "imageUrl": "not-a-valid-url"
                }
                """;

        mockMvc.perform(post("/api/admin/categories")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors.imageUrl").exists());
    }

    // 7. Category update
    @Test
    @WithMockUser(roles = "ADMIN")
    void updateCategory_asAdmin_updatesFieldsAndPreservesSlug() throws Exception {
        Category existing = new Category();
        existing.setName("Phase6A Original Herbs");
        existing.setSlug("phase6a-original-herbs");
        existing.setActive(true);
        existing = categoryRepository.saveAndFlush(existing);

        String body = """
                {
                  "name": "Phase6A Culinary Herbs",
                  "description": "Updated description",
                  "imageUrl": "https://example.com/herbs-updated.jpg",
                  "active": false
                }
                """;

        mockMvc.perform(put("/api/admin/categories/{id}", existing.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(existing.getId().toString()))
                .andExpect(jsonPath("$.name").value("Phase6A Culinary Herbs"))
                .andExpect(jsonPath("$.slug").value("phase6a-original-herbs"))
                .andExpect(jsonPath("$.description").value("Updated description"))
                .andExpect(jsonPath("$.imageUrl").value("https://example.com/herbs-updated.jpg"))
                .andExpect(jsonPath("$.active").value(false));
    }

    // 8. Inactive category visibility
    @Test
    @WithMockUser(roles = "ADMIN")
    void deactivatedCategory_hiddenFromPublicEndpointButVisibleToAdmin() throws Exception {
        Category existing = new Category();
        existing.setName("Phase6A Toggle Category");
        existing.setSlug("phase6a-toggle-category");
        existing.setActive(true);
        existing = categoryRepository.saveAndFlush(existing);

        String deactivateBody = """
                {
                  "name": "Phase6A Toggle Category",
                  "description": "Temporarily disabled",
                  "active": false
                }
                """;

        mockMvc.perform(put("/api/admin/categories/{id}", existing.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(deactivateBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        mockMvc.perform(get("/api/categories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].name", not(hasItem("Phase6A Toggle Category"))));

        mockMvc.perform(get("/api/admin/categories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].name", hasItem("Phase6A Toggle Category")));
    }

    // 9. Farmer forbidden access
    @Test
    @WithMockUser(roles = "FARMER")
    void adminEndpoints_asFarmer_returnForbidden() throws Exception {
        mockMvc.perform(get("/api/admin/categories"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/admin/categories")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Farmer Attempt\"}"))
                .andExpect(status().isForbidden());
    }

    // 10. Unauthorized access
    @Test
    void adminEndpoints_withoutAuthentication_returnUnauthorized() throws Exception {
        mockMvc.perform(get("/api/admin/categories"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/admin/categories")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Anon Attempt\"}"))
                .andExpect(status().isUnauthorized());
    }

    // 11. Unknown category ID
    @Test
    @WithMockUser(roles = "ADMIN")
    void updateCategory_unknownId_returnsNotFound() throws Exception {
        UUID unknownId = UUID.fromString("00000000-0000-0000-0000-000000000000");
        String body = """
                {
                  "name": "Missing Category",
                  "active": true
                }
                """;

        mockMvc.perform(put("/api/admin/categories/{id}", unknownId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Category not found"));
    }

    // 12. Invalid category ID
    @Test
    @WithMockUser(roles = "ADMIN")
    void updateCategory_invalidUuid_returnsBadRequest() throws Exception {
        String body = """
                {
                  "name": "Invalid UUID Category",
                  "active": true
                }
                """;

        mockMvc.perform(put("/api/admin/categories/not-a-uuid")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid value for 'id'"));
    }
}
