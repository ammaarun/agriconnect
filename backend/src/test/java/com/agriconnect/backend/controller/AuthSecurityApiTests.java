package com.agriconnect.backend.controller;

import com.agriconnect.backend.entity.Category;
import com.agriconnect.backend.entity.FarmerProfile;
import com.agriconnect.backend.entity.Product;
import com.agriconnect.backend.entity.User;
import com.agriconnect.backend.enums.AccountStatus;
import com.agriconnect.backend.enums.ApprovalStatus;
import com.agriconnect.backend.enums.FarmingType;
import com.agriconnect.backend.enums.MeasurementUnit;
import com.agriconnect.backend.enums.Role;
import com.agriconnect.backend.repository.CategoryRepository;
import com.agriconnect.backend.repository.FarmerProfileRepository;
import com.agriconnect.backend.repository.ProductRepository;
import com.agriconnect.backend.repository.UserRepository;
import com.agriconnect.backend.util.InMemoryUserRateLimiter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AuthSecurityApiTests {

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
    private PasswordEncoder passwordEncoder;
    @Autowired
    private InMemoryUserRateLimiter rateLimiter;

    private User consumer;
    private User farmerUser;
    private Product product;

    @BeforeEach
    void setUp() {
        rateLimiter.clearAll();
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        consumer = new User();
        consumer.setEmail("sec-cons-" + suffix + "@test.local");
        consumer.setPasswordHash(passwordEncoder.encode("Initial123"));
        consumer.setFullName("Security Consumer");
        consumer.setPhone("9876543210");
        consumer.setRole(Role.CONSUMER);
        consumer.setStatus(AccountStatus.ACTIVE);
        consumer = userRepository.save(consumer);

        farmerUser = new User();
        farmerUser.setEmail("sec-farm-" + suffix + "@test.local");
        farmerUser.setPasswordHash(passwordEncoder.encode("FarmerPass123"));
        farmerUser.setFullName("Security Farmer");
        farmerUser.setPhone("9876543211");
        farmerUser.setRole(Role.FARMER);
        farmerUser.setStatus(AccountStatus.ACTIVE);
        farmerUser = userRepository.save(farmerUser);

        FarmerProfile fp = new FarmerProfile();
        fp.setUser(farmerUser);
        fp.setFarmName("Sec Farm " + suffix);
        fp.setCity("Nashik");
        fp.setState("Maharashtra");
        fp.setApprovalStatus(ApprovalStatus.APPROVED);
        fp = farmerProfileRepository.save(fp);

        Category cat = new Category();
        cat.setName("Sec Veg " + suffix);
        cat.setSlug("sec-veg-" + suffix);
        cat.setActive(true);
        cat = categoryRepository.save(cat);

        product = new Product();
        product.setFarmer(fp);
        product.setCategory(cat);
        product.setName("Sec Spinach " + suffix);
        product.setPrice(new BigDecimal("40.00"));
        product.setUnit(MeasurementUnit.KG);
        product.setAvailableQuantity(new BigDecimal("10"));
        product.setFarmingType(FarmingType.ORGANIC);
        product.setApprovalStatus(ApprovalStatus.APPROVED);
        product.setActive(true);
        product = productRepository.save(product);
    }

    @AfterEach
    void tearDown() {
        rateLimiter.clearAll();
    }

    @Test
    void authenticatedPasswordChangeValidatesCurrentAndNewPasswordsSafely() throws Exception {
        mockMvc.perform(post("/api/me/change-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"Initial123\",\"newPassword\":\"Updated456\"}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/me/change-password")
                        .with(jwtFor(consumer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"WrongPass9\",\"newPassword\":\"Updated456\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Current password is incorrect"))
                .andExpect(content().string(not(containsString("Initial123"))))
                .andExpect(content().string(not(containsString("Updated456"))));

        mockMvc.perform(post("/api/me/change-password")
                        .with(jwtFor(consumer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"Initial123\",\"newPassword\":\"weak\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.newPassword").exists());

        mockMvc.perform(post("/api/me/change-password")
                        .with(jwtFor(consumer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"Initial123\",\"newPassword\":\"Updated456\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reauthenticationRecommended").value(true))
                .andExpect(content().string(not(containsString("Updated456"))));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + consumer.getEmail() + "\",\"password\":\"Initial123\"}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + consumer.getEmail() + "\",\"password\":\"Updated456\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty());
    }

    @Test
    void loginRegistrationAndImageUploadEnforceRateLimits() throws Exception {
        for (int i = 0; i < 20; i++) {
            rateLimiter.checkAllowed("127.0.0.1", "auth-login", 20, 60);
        }
        mockMvc.perform(post("/api/auth/login")
                        .header("X-Forwarded-For", "198.51.100.42")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + consumer.getEmail() + "\",\"password\":\"Initial123\"}"))
                .andExpect(status().isTooManyRequests());

        for (int i = 0; i < 10; i++) {
            rateLimiter.checkAllowed("127.0.0.1", "auth-register", 10, 60);
        }
        mockMvc.perform(post("/api/auth/register/consumer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName":"Burst User","email":"burst@test.local","password":"Password123","phone":"9876543219"}
                                """))
                .andExpect(status().isTooManyRequests());

        for (int i = 0; i < 20; i++) {
            rateLimiter.checkAllowed(farmerUser.getId(), "farmer-image-upload", 20, 60);
        }
        MockMultipartFile file = new MockMultipartFile(
                "file", "bad.txt", MediaType.TEXT_PLAIN_VALUE, "not-an-image".getBytes());
        mockMvc.perform(multipart("/api/farmer/products/{id}/images", product.getId())
                        .file(file)
                        .with(jwtFor(farmerUser)))
                .andExpect(status().isTooManyRequests());
    }

    private JwtRequestPostProcessor jwtFor(User user) {
        return jwt()
                .jwt(j -> j.subject(user.getId().toString()).claim("role", user.getRole().name()))
                .authorities(new SimpleGrantedAuthority("ROLE_" + user.getRole().name()));
    }
}
