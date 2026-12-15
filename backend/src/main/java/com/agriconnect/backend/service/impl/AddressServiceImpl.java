package com.agriconnect.backend.service.impl;

import com.agriconnect.backend.dto.AddressResponse;
import com.agriconnect.backend.dto.SaveAddressRequest;
import com.agriconnect.backend.entity.Address;
import com.agriconnect.backend.entity.User;
import com.agriconnect.backend.exception.BadRequestException;
import com.agriconnect.backend.exception.ResourceNotFoundException;
import com.agriconnect.backend.mapper.AddressMapper;
import com.agriconnect.backend.repository.AddressRepository;
import com.agriconnect.backend.repository.UserRepository;
import com.agriconnect.backend.service.AddressService;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class AddressServiceImpl implements AddressService {

    public static final int MAX_ADDRESSES_PER_USER = 10;

    private final AddressRepository addressRepository;
    private final UserRepository userRepository;
    private final AddressMapper addressMapper;

    public AddressServiceImpl(AddressRepository addressRepository,
                              UserRepository userRepository,
                              AddressMapper addressMapper) {
        this.addressRepository = addressRepository;
        this.userRepository = userRepository;
        this.addressMapper = addressMapper;
    }

    @Override
    @Transactional(readOnly = true)
    public List<AddressResponse> listMyAddresses(UUID userId) {
        return addressRepository.findByUserIdOrderByDefaultAddressDescCreatedAtDesc(userId).stream()
                .map(addressMapper::toResponse)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public AddressResponse getMyAddress(UUID userId, UUID addressId) {
        return addressMapper.toResponse(findOwnedAddress(userId, addressId));
    }

    @Override
    @Transactional
    public AddressResponse create(UUID userId, SaveAddressRequest request) {
        long existingCount = addressRepository.countByUserId(userId);
        if (existingCount >= MAX_ADDRESSES_PER_USER) {
            throw new BadRequestException("You can save at most " + MAX_ADDRESSES_PER_USER + " addresses");
        }

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        boolean shouldBeDefault = (existingCount == 0) || request.defaultAddress();
        if (shouldBeDefault) {
            clearDefaultAddress(userId, null);
        }

        Address address = new Address();
        address.setUser(user);
        applyFields(address, request);
        address.setDefaultAddress(shouldBeDefault);

        return addressMapper.toResponse(addressRepository.saveAndFlush(address));
    }

    @Override
    @Transactional
    public AddressResponse update(UUID userId, UUID addressId, SaveAddressRequest request) {
        Address address = findOwnedAddress(userId, addressId);
        applyFields(address, request);

        if (request.defaultAddress() && !address.isDefaultAddress()) {
            clearDefaultAddress(userId, address.getId());
            address.setDefaultAddress(true);
        }

        return addressMapper.toResponse(addressRepository.saveAndFlush(address));
    }

    @Override
    @Transactional
    public AddressResponse setDefault(UUID userId, UUID addressId) {
        Address address = findOwnedAddress(userId, addressId);
        if (address.isDefaultAddress()) {
            return addressMapper.toResponse(address);
        }

        clearDefaultAddress(userId, address.getId());
        address.setDefaultAddress(true);
        return addressMapper.toResponse(addressRepository.saveAndFlush(address));
    }

    @Override
    @Transactional
    public void delete(UUID userId, UUID addressId) {
        Address address = findOwnedAddress(userId, addressId);
        boolean wasDefault = address.isDefaultAddress();

        addressRepository.delete(address);
        addressRepository.flush();

        if (wasDefault) {
            List<Address> remaining = addressRepository
                    .findByUserIdOrderByDefaultAddressDescCreatedAtDesc(userId);
            if (!remaining.isEmpty()) {
                Address nextDefault = remaining.getFirst();
                nextDefault.setDefaultAddress(true);
                addressRepository.saveAndFlush(nextDefault);
            }
        }
    }

    private Address findOwnedAddress(UUID userId, UUID addressId) {
        Address address = addressRepository.findById(addressId)
                .orElseThrow(() -> new ResourceNotFoundException("Address not found"));
        if (!address.getUser().getId().equals(userId)) {
            throw new AccessDeniedException("You do not own this address");
        }
        return address;
    }

    private void clearDefaultAddress(UUID userId, UUID excludeAddressId) {
        addressRepository.findByUserIdAndDefaultAddressTrue(userId)
                .ifPresent(existing -> {
                    if (excludeAddressId == null || !existing.getId().equals(excludeAddressId)) {
                        existing.setDefaultAddress(false);
                        addressRepository.saveAndFlush(existing);
                    }
                });
    }

    private void applyFields(Address address, SaveAddressRequest request) {
        address.setLabel(trimToNull(request.label()));
        address.setRecipientName(request.recipientName().trim());
        address.setPhone(request.phone());
        address.setAddressLine1(request.addressLine1().trim());
        address.setAddressLine2(trimToNull(request.addressLine2()));
        address.setCity(request.city().trim());
        address.setDistrict(trimToNull(request.district()));
        address.setState(request.state().trim());
        address.setPincode(request.pincode().trim());
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
