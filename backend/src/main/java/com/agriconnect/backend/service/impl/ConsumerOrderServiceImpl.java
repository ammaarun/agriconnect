package com.agriconnect.backend.service.impl;

import com.agriconnect.backend.dto.CancelOrderRequest;
import com.agriconnect.backend.dto.CreateOrderRequest;
import com.agriconnect.backend.dto.CreateRefundRequest;
import com.agriconnect.backend.dto.OrderCancellationResponse;
import com.agriconnect.backend.dto.OrderResponse;
import com.agriconnect.backend.dto.OrderSummaryResponse;
import com.agriconnect.backend.dto.OrderTrackingResponse;
import com.agriconnect.backend.dto.PageResponse;
import com.agriconnect.backend.dto.RefundResponse;
import com.agriconnect.backend.entity.Address;
import com.agriconnect.backend.entity.Cart;
import com.agriconnect.backend.entity.CartItem;
import com.agriconnect.backend.entity.FarmerOrder;
import com.agriconnect.backend.entity.FarmerOrderStatusHistory;
import com.agriconnect.backend.entity.FarmerProfile;
import com.agriconnect.backend.entity.InventoryTransaction;
import com.agriconnect.backend.entity.Order;
import com.agriconnect.backend.entity.OrderItem;
import com.agriconnect.backend.entity.Payment;
import com.agriconnect.backend.entity.Product;
import com.agriconnect.backend.entity.Refund;
import com.agriconnect.backend.entity.User;
import com.agriconnect.backend.enums.FarmerOrderStatus;
import com.agriconnect.backend.enums.InventoryTransactionType;
import com.agriconnect.backend.enums.NotificationType;
import com.agriconnect.backend.enums.OrderStatus;
import com.agriconnect.backend.enums.PaymentStatus;
import com.agriconnect.backend.enums.RefundStatus;
import com.agriconnect.backend.exception.BadRequestException;
import com.agriconnect.backend.exception.InvalidStateException;
import com.agriconnect.backend.exception.ResourceNotFoundException;
import com.agriconnect.backend.mapper.OrderMapper;
import com.agriconnect.backend.repository.AddressRepository;
import com.agriconnect.backend.repository.CartItemRepository;
import com.agriconnect.backend.repository.CartRepository;
import com.agriconnect.backend.repository.FarmerOrderRepository;
import com.agriconnect.backend.repository.FarmerOrderStatusHistoryRepository;
import com.agriconnect.backend.repository.InventoryTransactionRepository;
import com.agriconnect.backend.repository.OrderRepository;
import com.agriconnect.backend.repository.PaymentRepository;
import com.agriconnect.backend.repository.ProductRepository;
import com.agriconnect.backend.repository.RefundRepository;
import com.agriconnect.backend.service.ConsumerOrderService;
import com.agriconnect.backend.service.DeliveryPricingService;
import com.agriconnect.backend.service.NotificationService;
import com.agriconnect.backend.service.PaymentService;
import com.agriconnect.backend.service.StockRestorationService;
import com.agriconnect.backend.util.PaginationUtil;
import com.agriconnect.backend.util.ProductPolicy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class ConsumerOrderServiceImpl implements ConsumerOrderService {

    private static final DateTimeFormatter ORDER_DATE_FMT =
            DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneOffset.UTC);

    private static final Set<FarmerOrderStatus> CANCELLABLE_SHIPMENT_STATUSES = EnumSet.of(
            FarmerOrderStatus.PLACED,
            FarmerOrderStatus.CONFIRMED,
            FarmerOrderStatus.PROCESSING,
            FarmerOrderStatus.PACKED
    );

    private final OrderRepository orderRepository;
    private final FarmerOrderRepository farmerOrderRepository;
    private final FarmerOrderStatusHistoryRepository statusHistoryRepository;
    private final AddressRepository addressRepository;
    private final CartRepository cartRepository;
    private final CartItemRepository cartItemRepository;
    private final ProductRepository productRepository;
    private final InventoryTransactionRepository inventoryTransactionRepository;
    private final PaymentRepository paymentRepository;
    private final RefundRepository refundRepository;
    private final DeliveryPricingService deliveryPricingService;
    private final StockRestorationService stockRestorationService;
    private final PaymentService paymentService;
    private final NotificationService notificationService;
    private final OrderMapper orderMapper;
    private final ProductActivitySupport activitySupport;

    public ConsumerOrderServiceImpl(OrderRepository orderRepository,
                                    FarmerOrderRepository farmerOrderRepository,
                                    FarmerOrderStatusHistoryRepository statusHistoryRepository,
                                    AddressRepository addressRepository,
                                    CartRepository cartRepository,
                                    CartItemRepository cartItemRepository,
                                    ProductRepository productRepository,
                                    InventoryTransactionRepository inventoryTransactionRepository,
                                    PaymentRepository paymentRepository,
                                    RefundRepository refundRepository,
                                    DeliveryPricingService deliveryPricingService,
                                    StockRestorationService stockRestorationService,
                                    PaymentService paymentService,
                                    NotificationService notificationService,
                                    OrderMapper orderMapper) {
        this(orderRepository, farmerOrderRepository, statusHistoryRepository, addressRepository,
                cartRepository, cartItemRepository, productRepository, inventoryTransactionRepository,
                paymentRepository, refundRepository, deliveryPricingService, stockRestorationService,
                paymentService, notificationService, orderMapper, null);
    }

    @Autowired
    public ConsumerOrderServiceImpl(OrderRepository orderRepository,
                                    FarmerOrderRepository farmerOrderRepository,
                                    FarmerOrderStatusHistoryRepository statusHistoryRepository,
                                    AddressRepository addressRepository,
                                    CartRepository cartRepository,
                                    CartItemRepository cartItemRepository,
                                    ProductRepository productRepository,
                                    InventoryTransactionRepository inventoryTransactionRepository,
                                    PaymentRepository paymentRepository,
                                    RefundRepository refundRepository,
                                    DeliveryPricingService deliveryPricingService,
                                    StockRestorationService stockRestorationService,
                                    PaymentService paymentService,
                                    NotificationService notificationService,
                                    OrderMapper orderMapper,
                                    ProductActivitySupport activitySupport) {
        this.orderRepository = orderRepository;
        this.farmerOrderRepository = farmerOrderRepository;
        this.statusHistoryRepository = statusHistoryRepository;
        this.addressRepository = addressRepository;
        this.cartRepository = cartRepository;
        this.cartItemRepository = cartItemRepository;
        this.productRepository = productRepository;
        this.inventoryTransactionRepository = inventoryTransactionRepository;
        this.paymentRepository = paymentRepository;
        this.refundRepository = refundRepository;
        this.deliveryPricingService = deliveryPricingService;
        this.stockRestorationService = stockRestorationService;
        this.paymentService = paymentService;
        this.notificationService = notificationService;
        this.orderMapper = orderMapper;
        this.activitySupport = activitySupport;
    }

    @Override
    @Transactional
    public PlaceOrderResult placeOrder(UUID userId, CreateOrderRequest request, String rawIdempotencyKey) {
        String idempotencyKey = deliveryPricingService.validateIdempotencyKey(rawIdempotencyKey);

        Order existingOrder = orderRepository.findByUserIdAndIdempotencyKey(userId, idempotencyKey)
                .orElse(null);
        if (existingOrder != null) {
            return new PlaceOrderResult(loadFullOrderResponse(existingOrder), false);
        }

        Address address = addressRepository.findById(request.addressId())
                .orElseThrow(() -> new ResourceNotFoundException("Address not found"));
        if (!address.getUser().getId().equals(userId)) {
            throw new AccessDeniedException("You do not own this address");
        }
        deliveryPricingService.assertServiceable(address);

        Cart cart = cartRepository.findByUserId(userId)
                .orElseThrow(() -> new BadRequestException("Your cart is empty"));
        List<CartItem> cartItems = cartItemRepository.findByCartIdOrderByCreatedAtAsc(cart.getId());
        if (cartItems.isEmpty()) {
            throw new BadRequestException("Your cart is empty");
        }

        // Lock all involved products in sorted UUID order to prevent overselling and deadlocks
        List<UUID> sortedProductIds = cartItems.stream()
                .map(ci -> ci.getProduct().getId())
                .distinct()
                .sorted()
                .toList();
        Map<UUID, Product> lockedProducts = productRepository.findAllByIdInForUpdate(sortedProductIds).stream()
                .collect(Collectors.toMap(Product::getId, Function.identity()));

        Map<UUID, List<CartItem>> groupedByFarmer = new LinkedHashMap<>();
        for (CartItem cartItem : cartItems) {
            Product product = lockedProducts.get(cartItem.getProduct().getId());
            if (product == null || !ProductPolicy.isPubliclyAvailable(product)) {
                throw new InvalidStateException(
                        "Product '" + cartItem.getProduct().getName() + "' is no longer available");
            }
            if (cartItem.getQuantity().compareTo(product.getAvailableQuantity()) > 0) {
                throw new InvalidStateException(
                        "Insufficient stock for '" + product.getName() + "' (available: "
                                + product.getAvailableQuantity() + ")");
            }
            groupedByFarmer.computeIfAbsent(product.getFarmer().getId(), k -> new ArrayList<>()).add(cartItem);
        }

        User consumerUser = address.getUser();
        Order order = new Order();
        order.setOrderNumber(generateOrderNumber());
        order.setUser(consumerUser);
        order.setStatus(OrderStatus.PLACED);
        order.setPaymentMethod(request.paymentMethod());
        order.setIdempotencyKey(idempotencyKey);
        copyShippingAddress(order, address);

        BigDecimal orderSubtotal = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal orderDelivery = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        List<InventoryTransaction> pendingLedger = new ArrayList<>();

        for (List<CartItem> farmerItems : groupedByFarmer.values()) {
            FarmerProfile farmer = lockedProducts.get(farmerItems.getFirst().getProduct().getId()).getFarmer();

            FarmerOrder farmerOrder = new FarmerOrder();
            farmerOrder.setFarmer(farmer);
            farmerOrder.setStatus(FarmerOrderStatus.PLACED);

            BigDecimal farmerSubtotal = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

            for (CartItem cartItem : farmerItems) {
                Product product = lockedProducts.get(cartItem.getProduct().getId());
                BigDecimal qty = cartItem.getQuantity();
                BigDecimal lineTotal = product.getPrice().multiply(qty).setScale(2, RoundingMode.HALF_UP);
                farmerSubtotal = farmerSubtotal.add(lineTotal);

                OrderItem orderItem = new OrderItem();
                orderItem.setProduct(product);
                orderItem.setProductName(product.getName());
                orderItem.setUnit(product.getUnit());
                orderItem.setUnitPrice(product.getPrice());
                orderItem.setQuantity(qty);
                orderItem.setLineTotal(lineTotal);
                farmerOrder.addItem(orderItem);

                BigDecimal remainingStock = product.getAvailableQuantity().subtract(qty);
                product.setAvailableQuantity(remainingStock);
                productRepository.save(product);

                InventoryTransaction tx = new InventoryTransaction();
                tx.setProduct(product);
                tx.setFarmerOrder(farmerOrder);
                tx.setType(InventoryTransactionType.SALE);
                tx.setQuantityChange(qty.negate());
                tx.setQuantityAfter(remainingStock);
                tx.setNote("Order " + order.getOrderNumber());
                tx.setCreatedBy(consumerUser);
                pendingLedger.add(tx);
            }

            BigDecimal deliveryCharge = deliveryPricingService.calculateFarmerDeliveryCharge(
                    farmer, address, farmerSubtotal);
            farmerOrder.setSubtotal(farmerSubtotal);
            farmerOrder.setDeliveryCharge(deliveryCharge);
            farmerOrder.setTotalAmount(farmerSubtotal.add(deliveryCharge));

            order.addFarmerOrder(farmerOrder);

            orderSubtotal = orderSubtotal.add(farmerSubtotal);
            orderDelivery = orderDelivery.add(deliveryCharge);
        }

        order.setSubtotal(orderSubtotal);
        order.setDeliveryCharge(orderDelivery);
        order.setTotalAmount(orderSubtotal.add(orderDelivery));

        Order savedOrder = orderRepository.saveAndFlush(order);

        List<FarmerOrderStatusHistory> historyEntries = new ArrayList<>();
        for (FarmerOrder fo : savedOrder.getFarmerOrders()) {
            FarmerOrderStatusHistory history = new FarmerOrderStatusHistory();
            history.setFarmerOrder(fo);
            history.setStatus(FarmerOrderStatus.PLACED);
            history.setChangedBy(consumerUser);
            history.setNote("Order placed");
            historyEntries.add(history);

            notificationService.notify(
                    fo.getFarmer().getUser(),
                    NotificationType.NEW_ORDER,
                    "New Order Received",
                    "Order " + savedOrder.getOrderNumber() + " has a new shipment for " + fo.getFarmer().getFarmName(),
                    fo.getId());
        }
        statusHistoryRepository.saveAll(historyEntries);
        inventoryTransactionRepository.saveAll(pendingLedger);

        notificationService.notify(
                consumerUser,
                NotificationType.NEW_ORDER,
                "Order Placed",
                "Your order " + savedOrder.getOrderNumber() + " has been placed successfully.",
                savedOrder.getId());

        cartItemRepository.deleteByCartId(cart.getId());
        cartItemRepository.flush();
        if (activitySupport != null) {
            activitySupport.invalidatePopularityCache();
        }

        return new PlaceOrderResult(loadFullOrderResponse(savedOrder), true);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<OrderSummaryResponse> listMyOrders(UUID userId, OrderStatus status, int page, int size) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), PaginationUtil.MAX_PAGE_SIZE);
        Pageable pageable = PageRequest.of(safePage, safeSize);

        Page<Order> result = (status == null)
                ? orderRepository.findByUserIdOrderByCreatedAtDesc(userId, pageable)
                : orderRepository.findByUserIdAndStatusOrderByCreatedAtDesc(userId, status, pageable);

        List<UUID> orderIds = result.getContent().stream().map(Order::getId).toList();
        Map<UUID, Integer> shipmentCounts = orderIds.isEmpty()
                ? Map.of()
                : farmerOrderRepository.findByOrderIdIn(orderIds).stream()
                        .collect(Collectors.groupingBy(
                                fo -> fo.getOrder().getId(),
                                Collectors.collectingAndThen(Collectors.counting(), Long::intValue)));

        return PageResponse.from(result.map(order ->
                orderMapper.toSummary(order, shipmentCounts.getOrDefault(order.getId(), 0))));
    }

    @Override
    @Transactional(readOnly = true)
    public OrderResponse getMyOrder(UUID userId, UUID orderId) {
        Order order = findOwnedOrder(userId, orderId);
        return loadFullOrderResponse(order);
    }

    @Override
    @Transactional(readOnly = true)
    public OrderTrackingResponse trackOrder(UUID userId, UUID orderId) {
        Order order = findOwnedOrder(userId, orderId);
        List<FarmerOrder> farmerOrders = farmerOrderRepository.findByOrderIdOrderByCreatedAtAsc(order.getId());
        Map<UUID, List<FarmerOrderStatusHistory>> historyByFarmerOrder = loadHistoryMap(farmerOrders);
        return orderMapper.toTrackingResponse(order, farmerOrders, historyByFarmerOrder);
    }

    @Override
    @Transactional
    public OrderCancellationResponse cancelOrder(UUID userId, UUID orderId, CancelOrderRequest request) {
        Order order = findOwnedOrder(userId, orderId);
        if (order.getStatus() == OrderStatus.CANCELLED) {
            throw new InvalidStateException("This order is already cancelled");
        }
        if (order.getStatus() == OrderStatus.COMPLETED) {
            throw new InvalidStateException("Completed orders cannot be cancelled");
        }

        List<FarmerOrder> farmerOrders = farmerOrderRepository.findByOrderIdOrderByCreatedAtAsc(order.getId());
        for (FarmerOrder fo : farmerOrders) {
            FarmerOrderStatus s = fo.getStatus();
            if (s != FarmerOrderStatus.REJECTED
                    && s != FarmerOrderStatus.CANCELLED
                    && !CANCELLABLE_SHIPMENT_STATUSES.contains(s)) {
                throw new InvalidStateException(
                        "Order cannot be cancelled after shipment status reaches " + s);
            }
        }

        String reason = request.reason().trim();
        User consumerUser = order.getUser();
        List<FarmerOrderStatusHistory> cancelHistories = new ArrayList<>();

        for (FarmerOrder fo : farmerOrders) {
            if (CANCELLABLE_SHIPMENT_STATUSES.contains(fo.getStatus())) {
                fo.setStatus(FarmerOrderStatus.CANCELLED);
                fo.setStatusReason(reason);
                farmerOrderRepository.save(fo);

                FarmerOrderStatusHistory history = new FarmerOrderStatusHistory();
                history.setFarmerOrder(fo);
                history.setStatus(FarmerOrderStatus.CANCELLED);
                history.setChangedBy(consumerUser);
                history.setNote("Cancelled by customer: " + reason);
                cancelHistories.add(history);

                stockRestorationService.restoreFarmerOrderStock(
                        fo, consumerUser, "Cancelled order " + order.getOrderNumber());

                notificationService.notify(
                        fo.getFarmer().getUser(),
                        NotificationType.ORDER_CANCELLED,
                        "Order Cancelled",
                        "Customer cancelled shipment for order " + order.getOrderNumber() + ".",
                        fo.getId());
            }
        }
        statusHistoryRepository.saveAll(cancelHistories);

        order.setStatus(OrderStatus.CANCELLED);
        order.setCancellationReason(reason);
        order.setCancelledAt(Instant.now());
        Order savedOrder = orderRepository.saveAndFlush(order);

        cancelPendingPayments(savedOrder);
        RefundResponse refund = processCancellationRefundIfPaid(savedOrder, reason);

        notificationService.notify(
                consumerUser,
                NotificationType.ORDER_CANCELLED,
                "Order Cancelled",
                "Order " + savedOrder.getOrderNumber() + " has been cancelled."
                        + (refund != null ? " Refund of INR " + refund.amount() + " processed." : ""),
                savedOrder.getId());

        return new OrderCancellationResponse(loadFullOrderResponse(savedOrder), refund);
    }

    private void cancelPendingPayments(Order order) {
        paymentRepository.findByOrderIdOrderByCreatedAtDesc(order.getId()).stream()
                .filter(p -> p.getStatus() == PaymentStatus.PENDING)
                .forEach(p -> {
                    p.setStatus(PaymentStatus.FAILED);
                    p.setFailureReason("Order cancelled");
                    paymentRepository.save(p);
                });
    }

    private RefundResponse processCancellationRefundIfPaid(Order order, String reason) {
        Payment paid = paymentRepository
                .findFirstByOrderIdAndStatusOrderByCreatedAtDesc(order.getId(), PaymentStatus.SUCCESS)
                .orElse(null);
        if (paid == null) {
            return null;
        }

        BigDecimal alreadyRefunded = refundRepository
                .findByPaymentIdAndStatusIn(paid.getId(), List.of(RefundStatus.PENDING, RefundStatus.PROCESSED))
                .stream()
                .map(Refund::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal remainingRefundable = paid.getAmount().subtract(alreadyRefunded);
        if (remainingRefundable.compareTo(BigDecimal.ZERO) <= 0) {
            return null;
        }

        return paymentService.refundPayment(
                paid.getId(),
                new CreateRefundRequest(null, remainingRefundable, "Order cancelled: " + reason));
    }

    private Order findOwnedOrder(UUID userId, UUID orderId) {
        Order order = orderRepository.findWithUserById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
        if (!order.getUser().getId().equals(userId)) {
            throw new AccessDeniedException("You do not own this order");
        }
        return order;
    }

    private OrderResponse loadFullOrderResponse(Order order) {
        List<FarmerOrder> farmerOrders = farmerOrderRepository.findByOrderIdOrderByCreatedAtAsc(order.getId());
        return orderMapper.toOrderResponse(order, farmerOrders, loadHistoryMap(farmerOrders));
    }

    private Map<UUID, List<FarmerOrderStatusHistory>> loadHistoryMap(List<FarmerOrder> farmerOrders) {
        List<UUID> foIds = farmerOrders.stream().map(FarmerOrder::getId).toList();
        return foIds.isEmpty()
                ? Map.of()
                : statusHistoryRepository.findByFarmerOrderIdInOrderByCreatedAtAsc(foIds).stream()
                        .collect(Collectors.groupingBy(h -> h.getFarmerOrder().getId()));
    }

    private void copyShippingAddress(Order order, Address address) {
        order.setShippingName(address.getRecipientName());
        order.setShippingPhone(address.getPhone());
        order.setShippingAddressLine1(address.getAddressLine1());
        order.setShippingAddressLine2(address.getAddressLine2());
        order.setShippingCity(address.getCity());
        order.setShippingDistrict(address.getDistrict());
        order.setShippingState(address.getState());
        order.setShippingPincode(address.getPincode());
    }

    private String generateOrderNumber() {
        String datePart = ORDER_DATE_FMT.format(Instant.now());
        String randomPart = UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
        return "AGR-" + datePart + "-" + randomPart;
    }
}
