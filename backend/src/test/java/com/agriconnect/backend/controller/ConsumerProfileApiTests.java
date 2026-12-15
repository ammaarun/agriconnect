package com.agriconnect.backend.controller;

import com.agriconnect.backend.entity.ConsumerProfile;
import com.agriconnect.backend.entity.User;
import com.agriconnect.backend.enums.Role;
import com.agriconnect.backend.repository.ConsumerProfileRepository;
import com.agriconnect.backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ConsumerProfileApiTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ConsumerProfileRepository consumerProfileRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private User consumerUser;

    @BeforeEach
    void setUp() {
        User user = new User();
        user.setEmail("phase8.consumer@test.local");
        user.setPasswordHash(passwordEncoder.encode("InitialPass1"));
        user.setFullName("Asha Patil");
        user.setPhone("9876543210");
        user.setRole(Role.CONSUMER);
        consumerUser = userRepository.saveAndFlush(user);

        ConsumerProfile profile = new ConsumerProfile();
        profile.setUser(consumerUser);
        consumerProfileRepository.saveAndFlush(profile);
    }

    @Test
    void getAndUpdateProfile_asConsumer_worksAndValidatesInput() throws Exception {
        mockMvc.perform(get("/api/consumer/profile")
                        .with(consumerJwt(consumerUser)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("phase8.consumer@test.local"))
                .andExpect(jsonPath("$.fullName").value("Asha Patil"))
                .andExpect(jsonPath("$.phone").value("9876543210"));

        String updateBody = """
                {
                  "fullName": "Asha R. Patil",
                  "phone": "9123456789"
                }
                """;

        mockMvc.perform(put("/api/consumer/profile")
                        .with(consumerJwt(consumerUser))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Asha R. Patil"))
                .andExpect(jsonPath("$.phone").value("9123456789"));

        String invalidPhoneBody = """
                {
                  "fullName": "Asha Patil",
                  "phone": "12345"
                }
                """;

        mockMvc.perform(put("/api/consumer/profile")
                        .with(consumerJwt(consumerUser))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidPhoneBody))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.phone").exists());
    }

    @Test
    void changePassword_verifiesCurrentPasswordAndUpdatesBcryptHash() throws Exception {
        // Wrong current password
        mockMvc.perform(patch("/api/consumer/profile/password")
                        .with(consumerJwt(consumerUser))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"WrongPass1\",\"newPassword\":\"UpdatedPass2\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Current password is incorrect"));

        // Weak new password
        mockMvc.perform(patch("/api/consumer/profile/password")
                        .with(consumerJwt(consumerUser))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"InitialPass1\",\"newPassword\":\"short\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.newPassword").exists());

        // Same as current password
        mockMvc.perform(patch("/api/consumer/profile/password")
                        .with(consumerJwt(consumerUser))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"InitialPass1\",\"newPassword\":\"InitialPass1\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("New password must be different from your current password"));

        // Valid password change
        mockMvc.perform(patch("/api/consumer/profile/password")
                        .with(consumerJwt(consumerUser))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"InitialPass1\",\"newPassword\":\"UpdatedPass2\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Password updated successfully"));

        User reloaded = userRepository.findById(consumerUser.getId()).orElseThrow();
        assertThat(passwordEncoder.matches("UpdatedPass2", reloaded.getPasswordHash())).isTrue();

        // Login succeeds with new password and fails with old password
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"phase8.consumer@test.local\",\"password\":\"InitialPass1\"}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"phase8.consumer@test.local\",\"password\":\"UpdatedPass2\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty());
    }

    @Test
    @WithMockUser(roles = "FARMER")
    void consumerProfile_asFarmer_returnsForbidden() throws Exception {
        mockMvc.perform(get("/api/consumer/profile"))
                .andExpect(status().isForbidden());
    }

    @Test
    void consumerProfile_unauthenticated_returnsUnauthorized() throws Exception {
        mockMvc.perform(get("/api/consumer/profile"))
                .andExpect(status().isUnauthorized());
    }

    private JwtRequestPostProcessor consumerJwt(User user) {
        return jwt()
                .jwt(builder -> builder.subject(user.getId().toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_CONSUMER"));
    }
}
