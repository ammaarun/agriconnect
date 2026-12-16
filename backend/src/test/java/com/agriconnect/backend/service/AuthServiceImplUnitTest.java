package com.agriconnect.backend.service;

import com.agriconnect.backend.dto.LoginRequest;
import com.agriconnect.backend.dto.LoginResponse;
import com.agriconnect.backend.dto.RegisterConsumerRequest;
import com.agriconnect.backend.dto.RegisterFarmerRequest;
import com.agriconnect.backend.dto.RegistrationResponse;
import com.agriconnect.backend.entity.FarmerProfile;
import com.agriconnect.backend.entity.User;
import com.agriconnect.backend.enums.AccountStatus;
import com.agriconnect.backend.enums.ApprovalStatus;
import com.agriconnect.backend.enums.Role;
import com.agriconnect.backend.exception.AccountBlockedException;
import com.agriconnect.backend.exception.DuplicateResourceException;
import com.agriconnect.backend.exception.InvalidCredentialsException;
import com.agriconnect.backend.repository.ConsumerProfileRepository;
import com.agriconnect.backend.repository.FarmerProfileRepository;
import com.agriconnect.backend.repository.UserRepository;
import com.agriconnect.backend.service.impl.AuthServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceImplUnitTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private FarmerProfileRepository farmerProfileRepository;
    @Mock
    private ConsumerProfileRepository consumerProfileRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private TokenService tokenService;

    private AuthServiceImpl authService;

    @BeforeEach
    void setUp() {
        when(passwordEncoder.encode("not-a-real-password")).thenReturn("$2a$10$dummyhash");
        authService = new AuthServiceImpl(
                userRepository, farmerProfileRepository, consumerProfileRepository, passwordEncoder, tokenService);
    }

    @Test
    void registerConsumerNormalizesEmailAndCreatesProfile() {
        when(userRepository.existsByEmail("asha@example.com")).thenReturn(false);
        when(passwordEncoder.encode("Pass1234")).thenReturn("$2a$10$encoded");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User saved = inv.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", UUID.randomUUID());
            return saved;
        });

        RegistrationResponse response = authService.registerConsumer(
                new RegisterConsumerRequest("Asha Rao", " Asha@Example.com ", "Pass1234", "9876543210"));

        assertThat(response.email()).isEqualTo("asha@example.com");
        assertThat(response.role()).isEqualTo(Role.CONSUMER);
        verify(consumerProfileRepository).save(any());
        verify(farmerProfileRepository, never()).save(any());
    }

    @Test
    void registerFarmerRejectsDuplicateEmail() {
        when(userRepository.existsByEmail("farmer@example.com")).thenReturn(true);

        assertThatThrownBy(() -> authService.registerFarmer(new RegisterFarmerRequest(
                "Ravi", "farmer@example.com", "Pass1234", "9876543211",
                "Green Farm", null, null, "Mandya", null, "Karnataka", "571401")))
                .isInstanceOf(DuplicateResourceException.class);
    }

    @Test
    void registerFarmerSavesPendingFarmerProfile() {
        when(userRepository.existsByEmail("ravi@example.com")).thenReturn(false);
        when(passwordEncoder.encode("Pass1234")).thenReturn("$2a$10$encoded");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User saved = inv.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", UUID.randomUUID());
            return saved;
        });

        authService.registerFarmer(new RegisterFarmerRequest(
                "Ravi Kumar", "ravi@example.com", "Pass1234", "9876543211",
                "Green Valley Farm", "Organic veggies", "Main Rd", "Mandya", "Mandya", "Karnataka", "571401"));

        ArgumentCaptor<FarmerProfile> captor = ArgumentCaptor.forClass(FarmerProfile.class);
        verify(farmerProfileRepository).save(captor.capture());
        assertThat(captor.getValue().getApprovalStatus()).isEqualTo(ApprovalStatus.PENDING);
        assertThat(captor.getValue().getFarmName()).isEqualTo("Green Valley Farm");
    }

    @Test
    void loginRunsDummyHashCheckForUnknownEmailAndRejectsBlockedAccounts() {
        when(userRepository.findByEmail("missing@example.com")).thenReturn(Optional.empty());
        when(passwordEncoder.matches("Pass1234", "$2a$10$dummyhash")).thenReturn(false);

        assertThatThrownBy(() -> authService.login(new LoginRequest("missing@example.com", "Pass1234")))
                .isInstanceOf(InvalidCredentialsException.class);
        verify(passwordEncoder).matches("Pass1234", "$2a$10$dummyhash");

        User blocked = new User();
        ReflectionTestUtils.setField(blocked, "id", UUID.randomUUID());
        blocked.setEmail("blocked@example.com");
        blocked.setPasswordHash("$2a$10$real");
        blocked.setRole(Role.CONSUMER);
        blocked.setStatus(AccountStatus.BLOCKED);
        when(userRepository.findByEmail("blocked@example.com")).thenReturn(Optional.of(blocked));
        when(passwordEncoder.matches("Pass1234", "$2a$10$real")).thenReturn(true);

        assertThatThrownBy(() -> authService.login(new LoginRequest("blocked@example.com", "Pass1234")))
                .isInstanceOf(AccountBlockedException.class);
    }

    @Test
    void loginReturnsJwtResponseForActiveUser() {
        User active = new User();
        UUID userId = UUID.randomUUID();
        ReflectionTestUtils.setField(active, "id", userId);
        active.setEmail("active@example.com");
        active.setFullName("Active User");
        active.setPasswordHash("$2a$10$real");
        active.setRole(Role.CONSUMER);
        active.setStatus(AccountStatus.ACTIVE);

        when(userRepository.findByEmail("active@example.com")).thenReturn(Optional.of(active));
        when(passwordEncoder.matches("Pass1234", "$2a$10$real")).thenReturn(true);
        when(tokenService.generateToken(active)).thenReturn("jwt-token-value");
        when(tokenService.getExpirationSeconds()).thenReturn(3600L);

        LoginResponse response = authService.login(new LoginRequest("Active@Example.com", "Pass1234"));

        assertThat(response.accessToken()).isEqualTo("jwt-token-value");
        assertThat(response.userId()).isEqualTo(userId);
        assertThat(response.role()).isEqualTo(Role.CONSUMER);
    }
}
