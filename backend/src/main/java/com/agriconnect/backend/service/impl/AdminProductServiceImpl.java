package com.agriconnect.backend.service.impl;

import com.agriconnect.backend.dto.PageResponse;
import com.agriconnect.backend.dto.ProductResponse;
import com.agriconnect.backend.entity.Product;
import com.agriconnect.backend.enums.ApprovalStatus;
import com.agriconnect.backend.enums.FarmingType;
import com.agriconnect.backend.exception.BadRequestException;
import com.agriconnect.backend.exception.InvalidStateException;
import com.agriconnect.backend.exception.ResourceNotFoundException;
import com.agriconnect.backend.mapper.ProductMapper;
import com.agriconnect.backend.repository.ProductRepository;
import com.agriconnect.backend.repository.ProductSpecifications;
import com.agriconnect.backend.service.AdminProductService;
import com.agriconnect.backend.util.PaginationUtil;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class AdminProductServiceImpl implements AdminProductService {

    private final ProductRepository productRepository;
    private final ProductMapper productMapper;

    public AdminProductServiceImpl(ProductRepository productRepository, ProductMapper productMapper) {
        this.productRepository = productRepository;
        this.productMapper = productMapper;
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<ProductResponse> list(ApprovalStatus status, Boolean active,
                                              int page, int size, String sortBy, String sortDir) {
        Pageable pageable = PaginationUtil.createPageable(
                page, size, sortBy, sortDir,
                ProductSpecifications.ALLOWED_SORT_FIELDS, "createdAt");

        Page<Product> result = productRepository.findAll(
                ProductSpecifications.filter(null, status, active), pageable);

        return PageResponse.from(result.map(productMapper::toResponse));
    }

    @Override
    @Transactional(readOnly = true)
    public ProductResponse get(UUID productId) {
        return productMapper.toResponse(find(productId));
    }

    @Override
    @Transactional
    public ProductResponse approve(UUID productId, boolean organicVerified) {
        Product product = find(productId);
        if (!product.isActive()) {
            throw new InvalidStateException("Cannot approve an inactive product");
        }
        if (product.getApprovalStatus() == ApprovalStatus.APPROVED) {
            throw new InvalidStateException("This product is already approved");
        }
        if (organicVerified && product.getFarmingType() != FarmingType.ORGANIC) {
            throw new BadRequestException("Only organic products can be organic-verified");
        }

        product.setApprovalStatus(ApprovalStatus.APPROVED);
        product.setRejectionReason(null);
        product.setOrganicVerified(organicVerified);

        return productMapper.toResponse(productRepository.saveAndFlush(product));
    }

    @Override
    @Transactional
    public ProductResponse reject(UUID productId, String reason) {
        Product product = find(productId);
        if (product.getApprovalStatus() == ApprovalStatus.REJECTED) {
            throw new InvalidStateException("This product is already rejected");
        }

        product.setApprovalStatus(ApprovalStatus.REJECTED);
        product.setRejectionReason(reason.trim());
        product.setOrganicVerified(false);

        return productMapper.toResponse(productRepository.saveAndFlush(product));
    }

    private Product find(UUID productId) {
        return productRepository.findWithDetailsById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
    }
}
