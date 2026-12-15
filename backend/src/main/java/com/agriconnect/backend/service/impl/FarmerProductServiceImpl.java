package com.agriconnect.backend.service.impl;

import com.agriconnect.backend.dto.AdjustStockRequest;
import com.agriconnect.backend.dto.CreateProductRequest;
import com.agriconnect.backend.dto.InventoryTransactionResponse;
import com.agriconnect.backend.dto.PageResponse;
import com.agriconnect.backend.dto.ProductResponse;
import com.agriconnect.backend.dto.UpdateProductRequest;
import com.agriconnect.backend.entity.Category;
import com.agriconnect.backend.entity.FarmerProfile;
import com.agriconnect.backend.entity.InventoryTransaction;
import com.agriconnect.backend.entity.Product;
import com.agriconnect.backend.enums.ApprovalStatus;
import com.agriconnect.backend.enums.FarmingType;
import com.agriconnect.backend.enums.InventoryTransactionType;
import com.agriconnect.backend.exception.BadRequestException;
import com.agriconnect.backend.exception.InvalidStateException;
import com.agriconnect.backend.exception.ResourceNotFoundException;
import com.agriconnect.backend.mapper.InventoryTransactionMapper;
import com.agriconnect.backend.mapper.ProductMapper;
import com.agriconnect.backend.repository.CategoryRepository;
import com.agriconnect.backend.repository.FarmerProfileRepository;
import com.agriconnect.backend.repository.InventoryTransactionRepository;
import com.agriconnect.backend.repository.ProductRepository;
import com.agriconnect.backend.repository.ProductSpecifications;
import com.agriconnect.backend.service.FarmerProductService;
import com.agriconnect.backend.util.PaginationUtil;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Service
public class FarmerProductServiceImpl implements FarmerProductService {

    private static final Set<String> PERISHABLE_KEYWORDS = Set.of(
            "dairy", "milk", "curd", "paneer", "butter", "ghee",
            "meat", "fish", "seafood", "poultry", "egg", "bakery", "perishable"
    );

    private final ProductRepository productRepository;
    private final FarmerProfileRepository farmerProfileRepository;
    private final CategoryRepository categoryRepository;
    private final InventoryTransactionRepository inventoryTransactionRepository;
    private final ProductMapper productMapper;
    private final InventoryTransactionMapper inventoryTransactionMapper;

    public FarmerProductServiceImpl(ProductRepository productRepository,
                                    FarmerProfileRepository farmerProfileRepository,
                                    CategoryRepository categoryRepository,
                                    InventoryTransactionRepository inventoryTransactionRepository,
                                    ProductMapper productMapper,
                                    InventoryTransactionMapper inventoryTransactionMapper) {
        this.productRepository = productRepository;
        this.farmerProfileRepository = farmerProfileRepository;
        this.categoryRepository = categoryRepository;
        this.inventoryTransactionRepository = inventoryTransactionRepository;
        this.productMapper = productMapper;
        this.inventoryTransactionMapper = inventoryTransactionMapper;
    }

    @Override
    @Transactional
    public ProductResponse create(UUID userId, CreateProductRequest request) {
        FarmerProfile farmer = findFarmerByUserId(userId);
        if (farmer.getApprovalStatus() != ApprovalStatus.APPROVED) {
            throw new InvalidStateException("Only approved farmers can create products");
        }

        Category category = findActiveCategory(request.categoryId());
        validateDates(category, request.harvestDate(), request.expiryDate());

        Product product = new Product();
        product.setFarmer(farmer);
        product.setCategory(category);
        product.setName(request.name().trim());
        product.setDescription(trimToNull(request.description()));
        product.setPrice(request.price());
        product.setUnit(request.unit());
        product.setAvailableQuantity(request.availableQuantity());
        product.setHarvestDate(request.harvestDate());
        product.setExpiryDate(request.expiryDate());
        product.setFarmingType(request.farmingType() != null ? request.farmingType() : FarmingType.CONVENTIONAL);
        product.setOrganicVerified(false);
        product.setLocation(trimToNull(request.location()));
        product.setApprovalStatus(ApprovalStatus.PENDING);
        product.setActive(true);

        Product saved = productRepository.saveAndFlush(product);

        if (saved.getAvailableQuantity().compareTo(BigDecimal.ZERO) > 0) {
            recordInventory(saved, InventoryTransactionType.INITIAL,
                    saved.getAvailableQuantity(), saved.getAvailableQuantity(),
                    "Initial stock", farmer);
        }

        return productMapper.toResponse(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<ProductResponse> listMyProducts(UUID userId, ApprovalStatus status, Boolean active,
                                                        int page, int size, String sortBy, String sortDir) {
        FarmerProfile farmer = findFarmerByUserId(userId);
        Pageable pageable = PaginationUtil.createPageable(
                page, size, sortBy, sortDir,
                ProductSpecifications.ALLOWED_SORT_FIELDS, "createdAt");

        Page<Product> result = productRepository.findAll(
                ProductSpecifications.filter(farmer.getId(), status, active), pageable);

        return PageResponse.from(result.map(productMapper::toResponse));
    }

    @Override
    @Transactional(readOnly = true)
    public ProductResponse getMyProduct(UUID userId, UUID productId) {
        FarmerProfile farmer = findFarmerByUserId(userId);
        Product product = findOwnedProduct(farmer, productId);
        return productMapper.toResponse(product);
    }

    @Override
    @Transactional
    public ProductResponse update(UUID userId, UUID productId, UpdateProductRequest request) {
        FarmerProfile farmer = findFarmerByUserId(userId);
        Product product = findOwnedProduct(farmer, productId);

        if (!product.isActive()) {
            throw new InvalidStateException("Cannot update a deleted product");
        }

        Category category = findActiveCategory(request.categoryId());
        validateDates(category, request.harvestDate(), request.expiryDate());

        FarmingType newFarmingType = request.farmingType() != null
                ? request.farmingType()
                : FarmingType.CONVENTIONAL;

        product.setCategory(category);
        product.setName(request.name().trim());
        product.setDescription(trimToNull(request.description()));
        product.setPrice(request.price());
        product.setUnit(request.unit());
        product.setHarvestDate(request.harvestDate());
        product.setExpiryDate(request.expiryDate());
        product.setFarmingType(newFarmingType);
        product.setLocation(trimToNull(request.location()));

        if (newFarmingType != FarmingType.ORGANIC) {
            product.setOrganicVerified(false);
        }

        // Rejected products return to PENDING review once updated
        if (product.getApprovalStatus() == ApprovalStatus.REJECTED) {
            product.setApprovalStatus(ApprovalStatus.PENDING);
            product.setRejectionReason(null);
            product.setOrganicVerified(false);
        }

        return productMapper.toResponse(productRepository.saveAndFlush(product));
    }

    @Override
    @Transactional
    public ProductResponse softDelete(UUID userId, UUID productId) {
        FarmerProfile farmer = findFarmerByUserId(userId);
        Product product = findOwnedProduct(farmer, productId);

        if (!product.isActive()) {
            throw new InvalidStateException("Product is already deleted");
        }

        product.setActive(false);
        return productMapper.toResponse(productRepository.saveAndFlush(product));
    }

    @Override
    @Transactional
    public ProductResponse adjustStock(UUID userId, UUID productId, AdjustStockRequest request) {
        FarmerProfile farmer = findFarmerByUserId(userId);
        Product product = findOwnedProduct(farmer, productId);

        if (!product.isActive()) {
            throw new InvalidStateException("Cannot adjust stock for a deleted product");
        }

        InventoryTransactionType type = request.type();
        if (type != InventoryTransactionType.RESTOCK && type != InventoryTransactionType.ADJUSTMENT) {
            throw new BadRequestException("Farmers can only use RESTOCK or ADJUSTMENT for stock updates");
        }

        BigDecimal change = request.quantityChange();
        if (change.compareTo(BigDecimal.ZERO) == 0) {
            throw new BadRequestException("Quantity change cannot be zero");
        }
        if (type == InventoryTransactionType.RESTOCK && change.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BadRequestException("Restock quantity must be positive");
        }

        BigDecimal newQuantity = product.getAvailableQuantity().add(change);
        if (newQuantity.compareTo(BigDecimal.ZERO) < 0) {
            throw new BadRequestException("Stock cannot become negative");
        }

        product.setAvailableQuantity(newQuantity);
        Product saved = productRepository.saveAndFlush(product);

        recordInventory(saved, type, change, newQuantity, trimToNull(request.note()), farmer);

        return productMapper.toResponse(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<InventoryTransactionResponse> listInventoryHistory(UUID userId, UUID productId,
                                                                           int page, int size) {
        FarmerProfile farmer = findFarmerByUserId(userId);
        Product product = findOwnedProduct(farmer, productId);

        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), PaginationUtil.MAX_PAGE_SIZE);
        Pageable pageable = PageRequest.of(safePage, safeSize);

        Page<InventoryTransaction> result = inventoryTransactionRepository
                .findByProductIdOrderByCreatedAtDesc(product.getId(), pageable);

        return PageResponse.from(result.map(inventoryTransactionMapper::toResponse));
    }

    private FarmerProfile findFarmerByUserId(UUID userId) {
        return farmerProfileRepository.findByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Farmer profile not found"));
    }

    private Product findOwnedProduct(FarmerProfile farmer, UUID productId) {
        Product product = productRepository.findWithDetailsById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
        if (!product.getFarmer().getId().equals(farmer.getId())) {
            throw new AccessDeniedException("You do not own this product");
        }
        return product;
    }

    private Category findActiveCategory(UUID categoryId) {
        Category category = categoryRepository.findById(categoryId)
                .orElseThrow(() -> new ResourceNotFoundException("Category not found"));
        if (!category.isActive()) {
            throw new InvalidStateException("Selected category is not active");
        }
        return category;
    }

    private void validateDates(Category category, LocalDate harvestDate, LocalDate expiryDate) {
        if (expiryDate != null && harvestDate != null && expiryDate.isBefore(harvestDate)) {
            throw new BadRequestException("Expiry date cannot be before harvest date");
        }
        if (isPerishableCategory(category) && expiryDate == null) {
            throw new BadRequestException("Expiry date is required for perishable categories");
        }
    }

    private boolean isPerishableCategory(Category category) {
        String combined = (category.getSlug() + " " + category.getName()).toLowerCase(Locale.ROOT);
        for (String keyword : PERISHABLE_KEYWORDS) {
            if (combined.contains(keyword)) {
                return true;
            }
        }
        return false;
    }

    private void recordInventory(Product product, InventoryTransactionType type,
                                 BigDecimal change, BigDecimal after, String note,
                                 FarmerProfile farmer) {
        InventoryTransaction tx = new InventoryTransaction();
        tx.setProduct(product);
        tx.setType(type);
        tx.setQuantityChange(change);
        tx.setQuantityAfter(after);
        tx.setNote(note);
        tx.setCreatedBy(farmer.getUser());
        inventoryTransactionRepository.save(tx);
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
