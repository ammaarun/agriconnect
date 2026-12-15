package com.agriconnect.backend.service.impl;

import com.agriconnect.backend.dto.FarmerOrderResponse;
import com.agriconnect.backend.dto.PageResponse;
import com.agriconnect.backend.dto.UpdateFarmerOrderStatusRequest;
import com.agriconnect.backend.entity.FarmerOrder;
import com.agriconnect.backend.entity.FarmerOrderStatusHistory;
import com.agriconnect.backend.entity.FarmerProfile;
import com.agriconnect.backend.entity.InventoryTransaction;
import com.agriconnect.backend.entity.Order;
import com.agriconnect.backend.entity.OrderItem;
import com.agriconnect.backend.entity.Product;
import com.agriconnect.backend.enums.FarmerOrderStatus;
import com.agriconnect.backend.enums.InventoryTransactionType;
import com.agriconnect.backend.enums.OrderStatus;
import com.agriconnect.backend.exception.BadRequestException;
import com.agriconnect.backend.exception.InvalidStateException;
import com.agriconnect.backend.exception.ResourceNotFoundException;
import com.agriconnect.backend.mapper.OrderMapper;
import com.agriconnect.backend.repository.FarmerOrderRepository;
import com.agriconnect.backend.repository.FarmerOrderStatusHistoryRepository;
import com.agriconnect.backend.repository.FarmerProfileRepository;
import com.agriconnect.backend.repository.InventoryTransactionRepository;
import com.agriconnect.backend.repository.OrderRepository;
import com.agriconnect.backend.repository.ProductRepository;
import com.agriconnect.backend.service.FarmerOrderService;
import com.agriconnect.backend.util.PaginationUtil;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class FarmerOrderServiceImpl implements FarmerOrderService {

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of("createdAt", "updatedAt", "totalAmount", "status");

    private static final Map<FarmerOrderStatus, Set<FarmerOrderStatus>> ALLOWED_TRANSITIONS;

    static {
        Map<FarmerOrderStatus, Set<FarmerOrderStatus>> transitions = new EnumMap<>(FarmerOrderStatus.class);
        transitions.put(FarmerOrderStatus.PLACED,
                Set.of(FarmerOrderStatus.CONFIRMED, FarmerOrderStatus.REJECTED));
        transitions.put(FarmerOrderStatus.CONFIRMED,
                Set.of(FarmerOrderStatus.PROCESSING, FarmerOrderStatus.PACKED));
        transitions.put(FarmerOrderStatus.PROCESSING,
                Set.of(FarmerOrderStatus.PACKED));
        transitions.put(FarmerOrderStatus.PACKED,
                Set.of(FarmerOrderStatus.SHIPPED));
        transitions.put(FarmerOrderStatus.SHIPPED,
                Set.of(FarmerOrderStatus.OUT_FOR_DELIVERY, FarmerOrderStatus.DELIVERED));
        transitions.put(FarmerOrderStatus.OUT_FOR_DELIVERY,
                Set.of(FarmerOrderStatus.DELIVERED));
        ALLOWED_TRANSITIONS = Map.copyOf(transitions);
    }

    private final FarmerOrderRepository farmerOrderRepository;
    private final FarmerOrderStatusHistoryRepository statusHistoryRepository;
    private final FarmerProfileRepository farmerProfileRepository;
    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final InventoryTransactionRepository inventoryTransactionRepository;
    private final OrderMapper orderMapper;

    public FarmerOrderServiceImpl(FarmerOrderRepository farmerOrderRepository,
                                  FarmerOrderStatusHistoryRepository statusHistoryRepository,
                                  FarmerProfileRepository farmerProfileRepository,
                                  OrderRepository orderRepository,
                                  ProductRepository productRepository,
                                  InventoryTransactionRepository inventoryTransactionRepository,
                                  OrderMapper orderMapper) {
        this.farmerOrderRepository = farmerOrderRepository;
        this.statusHistoryRepository = statusHistoryRepository;
        this.farmerProfileRepository = farmerProfileRepository;
        this.orderRepository = orderRepository;
        this.productRepository = productRepository;
        this.inventoryTransactionRepository = inventoryTransactionRepository;
        this.orderMapper = orderMapper;
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<FarmerOrderResponse> listMyOrders(UUID userId, FarmerOrderStatus status,
                                                          int page, int size, String sortBy, String sortDir) {
        FarmerProfile farmer = findFarmerByUserId(userId);
        Pageable pageable = PaginationUtil.createPageable(
                page, size, sortBy, sortDir, ALLOWED_SORT_FIELDS, "createdAt");

        Page<FarmerOrder> result = (status == null)
                ? farmerOrderRepository.findByFarmerId(farmer.getId(), pageable)
                : farmerOrderRepository.findByFarmerIdAndStatus(farmer.getId(), status, pageable);

        List<UUID> foIds = result.getContent().stream().map(FarmerOrder::getId).toList();
        Map<UUID, List<FarmerOrderStatusHistory>> historyByFo = foIds.isEmpty()
                ? Map.of()
                : statusHistoryRepository.findByFarmerOrderIdInOrderByCreatedAtAsc(foIds).stream()
                        .collect(Collectors.groupingBy(h -> h.getFarmerOrder().getId()));

        return PageResponse.from(result.map(fo ->
                orderMapper.toFarmerOrderResponse(fo, historyByFo.getOrDefault(fo.getId(), List.of()))));
    }

    @Override
    @Transactional(readOnly = true)
    public FarmerOrderResponse getMyOrder(UUID userId, UUID farmerOrderId) {
        FarmerProfile farmer = findFarmerByUserId(userId);
        FarmerOrder farmerOrder = findOwnedFarmerOrder(farmer, farmerOrderId);
        List<FarmerOrderStatusHistory> history =
                statusHistoryRepository.findByFarmerOrderIdOrderByCreatedAtAsc(farmerOrder.getId());
        return orderMapper.toFarmerOrderResponse(farmerOrder, history);
    }

    @Override
    @Transactional
    public FarmerOrderResponse updateStatus(UUID userId, UUID farmerOrderId,
                                            UpdateFarmerOrderStatusRequest request) {
        FarmerProfile farmer = findFarmerByUserId(userId);
        FarmerOrder farmerOrder = findOwnedFarmerOrder(farmer, farmerOrderId);

        FarmerOrderStatus current = farmerOrder.getStatus();
        FarmerOrderStatus target = request.status();

        Set<FarmerOrderStatus> allowed = ALLOWED_TRANSITIONS.getOrDefault(current, Set.of());
        if (!allowed.contains(target)) {
            throw new InvalidStateException(
                    "Cannot transition order from " + current + " to " + target);
        }

        String note = (request.note() != null && !request.note().isBlank())
                ? request.note().trim()
                : null;

        if (target == FarmerOrderStatus.REJECTED) {
            if (note == null) {
                throw new BadRequestException("A reason note is required when rejecting an order");
            }
            farmerOrder.setStatusReason(note);
            restoreStockOnRejection(farmerOrder, farmer);
        }

        if (target == FarmerOrderStatus.DELIVERED) {
            farmerOrder.setDeliveredAt(Instant.now());
        }

        farmerOrder.setStatus(target);
        FarmerOrder saved = farmerOrderRepository.saveAndFlush(farmerOrder);

        FarmerOrderStatusHistory entry = new FarmerOrderStatusHistory();
        entry.setFarmerOrder(saved);
        entry.setStatus(target);
        entry.setChangedBy(farmer.getUser());
        entry.setNote(note != null ? note : "Status updated to " + target);
        statusHistoryRepository.saveAndFlush(entry);

        syncParentOrderStatus(saved.getOrder());

        List<FarmerOrderStatusHistory> history =
                statusHistoryRepository.findByFarmerOrderIdOrderByCreatedAtAsc(saved.getId());
        return orderMapper.toFarmerOrderResponse(saved, history);
    }

    private void restoreStockOnRejection(FarmerOrder farmerOrder, FarmerProfile farmer) {
        List<OrderItem> items = farmerOrder.getItems();
        if (items.isEmpty()) {
            return;
        }
        List<UUID> sortedProductIds = items.stream()
                .map(i -> i.getProduct().getId())
                .distinct()
                .sorted()
                .toList();
        Map<UUID, Product> lockedProducts = productRepository.findAllByIdInForUpdate(sortedProductIds).stream()
                .collect(Collectors.toMap(Product::getId, Function.identity()));

        List<InventoryTransaction> restorations = new ArrayList<>();
        for (OrderItem item : items) {
            Product product = lockedProducts.get(item.getProduct().getId());
            BigDecimal restoredQty = product.getAvailableQuantity().add(item.getQuantity());
            product.setAvailableQuantity(restoredQty);
            productRepository.save(product);

            InventoryTransaction tx = new InventoryTransaction();
            tx.setProduct(product);
            tx.setFarmerOrder(farmerOrder);
            tx.setType(InventoryTransactionType.CANCELLATION_RESTORE);
            tx.setQuantityChange(item.getQuantity());
            tx.setQuantityAfter(restoredQty);
            tx.setNote("Farmer rejected order " + farmerOrder.getOrder().getOrderNumber());
            tx.setCreatedBy(farmer.getUser());
            restorations.add(tx);
        }
        inventoryTransactionRepository.saveAll(restorations);
    }

    private void syncParentOrderStatus(Order order) {
        List<FarmerOrder> siblings = farmerOrderRepository.findByOrderIdOrderByCreatedAtAsc(order.getId());
        boolean allDelivered = siblings.stream()
                .allMatch(fo -> fo.getStatus() == FarmerOrderStatus.DELIVERED);
        boolean allCancelledOrRejected = siblings.stream()
                .allMatch(fo -> fo.getStatus() == FarmerOrderStatus.REJECTED
                        || fo.getStatus() == FarmerOrderStatus.CANCELLED);

        if (allDelivered) {
            order.setStatus(OrderStatus.COMPLETED);
            orderRepository.save(order);
        } else if (allCancelledOrRejected) {
            order.setStatus(OrderStatus.CANCELLED);
            order.setCancelledAt(Instant.now());
            order.setCancellationReason("All farmer shipments were rejected or cancelled");
            orderRepository.save(order);
        }
    }

    private FarmerProfile findFarmerByUserId(UUID userId) {
        return farmerProfileRepository.findByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Farmer profile not found"));
    }

    private FarmerOrder findOwnedFarmerOrder(FarmerProfile farmer, UUID farmerOrderId) {
        FarmerOrder fo = farmerOrderRepository.findWithDetailsById(farmerOrderId)
                .orElseThrow(() -> new ResourceNotFoundException("Farmer order not found"));
        if (!fo.getFarmer().getId().equals(farmer.getId())) {
            throw new AccessDeniedException("You do not own this order");
        }
        return fo;
    }
}
