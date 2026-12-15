package com.agriconnect.backend.controller;

import com.agriconnect.backend.dto.AddressResponse;
import com.agriconnect.backend.dto.SaveAddressRequest;
import com.agriconnect.backend.service.AddressService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

// Only users with the CONSUMER role reach /api/consumer/** (see SecurityConfig).
@RestController
@RequestMapping("/api/consumer/addresses")
public class AddressController {

    private final AddressService addressService;

    public AddressController(AddressService addressService) {
        this.addressService = addressService;
    }

    @GetMapping
    public List<AddressResponse> list(@AuthenticationPrincipal Jwt jwt) {
        return addressService.listMyAddresses(UUID.fromString(jwt.getSubject()));
    }

    @GetMapping("/{id}")
    public AddressResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return addressService.getMyAddress(UUID.fromString(jwt.getSubject()), id);
    }

    @PostMapping
    public ResponseEntity<AddressResponse> create(@AuthenticationPrincipal Jwt jwt,
                                                  @Valid @RequestBody SaveAddressRequest request) {
        AddressResponse created = addressService.create(UUID.fromString(jwt.getSubject()), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PutMapping("/{id}")
    public AddressResponse update(@AuthenticationPrincipal Jwt jwt,
                                  @PathVariable UUID id,
                                  @Valid @RequestBody SaveAddressRequest request) {
        return addressService.update(UUID.fromString(jwt.getSubject()), id, request);
    }

    @PatchMapping("/{id}/default")
    public AddressResponse setDefault(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return addressService.setDefault(UUID.fromString(jwt.getSubject()), id);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        addressService.delete(UUID.fromString(jwt.getSubject()), id);
        return ResponseEntity.noContent().build();
    }
}
