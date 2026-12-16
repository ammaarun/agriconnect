package com.agriconnect.backend.service.impl;

import com.agriconnect.backend.dto.AdminDashboardResponse;
import com.agriconnect.backend.dto.ConsumerDashboardResponse;
import com.agriconnect.backend.dto.FarmerDashboardResponse;
import com.agriconnect.backend.dto.FarmerOrderResponse;
import com.agriconnect.backend.dto.OrderSummaryResponse;
import com.agriconnect.backend.dto.ProductResponse;
import com.agriconnect.backend.entity.FarmerProfile;
import com.agriconnect.backend.enums.AccountStatus;
import com.agriconnect.backend.enums.ApprovalStatus;
import com.agriconnect.backend.enums.ComplaintStatus;
import com.agriconnect.backend.enums.FarmerOrderStatus;
import com.agriconnect.backend.enums.OrderStatus;
import com.agriconnect.backend.enums.PaymentStatus;
import com.agriconnect.backend.enums.RefundStatus;
import com.agriconnect.backend.enums.ReviewStatus;
import com.agriconnect.backend.enums.Role;
import com.agriconnect.backend.exception.ResourceNotFoundException;
import com.agriconnect.backend.mapper.ProductMapper;
import com.agriconnect.backend.repository.AddressRepository;
import com.agriconnect.backend.repository.CartItemRepository;
import com.agriconnect.backend.repository.CategoryRepository;
import com.agriconnect.backend.repository.ComplaintRepository;
import com.agriconnect.backend.repository.FarmerOrderRepository;
import com.agriconnect.backend.repository.FarmerProfileRepository;
import com.agriconnect.backend.repository.NotificationRepository;
import com.agriconnect.backend.repository.OrderRepository;
import com.agriconnect.backend.repository.PaymentRepository;
import com.agriconnect.backend.repository.ProductRepository;
import com.agriconnect.backend.repository.RefundRepository;
import com.agriconnect.backend.repository.ReviewRepository;
import com.agriconnect.backend.repository.UserRepository;
import com.agriconnect.backend.repository.WishlistItemRepository;
import com.agriconnect.backend.service.ConsumerOrderService;
import com.agriconnect.backend.service.DashboardService;
import com.agriconnect.backend.service.FarmerOrderService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Service
public class DashboardServiceImpl implements DashboardService {

    private static final BigDecimal LOW_STOCK_THRESHOLD = new BigDecimal("5");

    private static final List<FarmerOrderStatus> FARMER_PENDING_STATUSES = List.of(
            FarmerOrderStatus.PLACED,
            FarmerOrderStatus.CONFIRMED,
            FarmerOrderStatus.PROCESSING,
            FarmerOrderStatus.PACKED
    );
    private static final List<FarmerOrderStatus> FARMER_SHIPPED_STATUSES = List.of(
            FarmerOrderStatus.SHIPPED,
            FarmerOrderStatus.OUT_FOR_DELIVERY
    );
    private static final List<FarmerOrderStatus> FARMER_ACTIVE_EARNING_STATUSES = List.of(
            FarmerOrderStatus.PLACED,
            FarmerOrderStatus.CONFIRMED,
            FarmerOrderStatus.PROCESSING,
            FarmerOrderStatus.PACKED,
            FarmerOrderStatus.SHIPPED,
            FarmerOrderStatus.OUT_FOR_DELIVERY
    );
    private static final List<FarmerOrderStatus> FARMER_CANCELLED_STATUSES = List.of(
            FarmerOrderStatus.REJECTED,
            FarmerOrderStatus.CANCELLED,
            FarmerOrderStatus.RETURNED
    );
    private static final List<ComplaintStatus> OPEN_COMPLAINT_STATUSES = List.of(
            ComplaintStatus.OPEN,
            ComplaintStatus.IN_REVIEW
    );

    private final FarmerProfileRepository farmerProfileRepository;
    private final ProductRepository productRepository;
    private final FarmerOrderRepository farmerOrderRepository;
    private final OrderRepository orderRepository;
    private final CartItemRepository cartItemRepository;
    private final WishlistItemRepository wishlistItemRepository;
    private final AddressRepository addressRepository;
    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;
    private final CategoryRepository categoryRepository;
    private final PaymentRepository paymentRepository;
    private final RefundRepository refundRepository;
    private final ReviewRepository reviewRepository;
    private final ComplaintRepository complaintRepository;
    private final FarmerOrderService farmerOrderService;
    private final ConsumerOrderService consumerOrderService;
    private final ProductMapper productMapper;

    public DashboardServiceImpl(FarmerProfileRepository farmerProfileRepository,
                                ProductRepository productRepository,
                                FarmerOrderRepository farmerOrderRepository,
                                OrderRepository orderRepository,
                                CartItemRepository cartItemRepository,
                                WishlistItemRepository wishlistItemRepository,
                                AddressRepository addressRepository,
                                NotificationRepository notificationRepository,
                                UserRepository userRepository,
                                CategoryRepository categoryRepository,
                                PaymentRepository paymentRepository,
                                RefundRepository refundRepository,
                                ReviewRepository reviewRepository,
                                ComplaintRepository complaintRepository,
                                FarmerOrderService farmerOrderService,
                                ConsumerOrderService consumerOrderService,
                                ProductMapper productMapper) {
        this.farmerProfileRepository = farmerProfileRepository;
        this.productRepository = productRepository;
        this.farmerOrderRepository = farmerOrderRepository;
        this.orderRepository = orderRepository;
        this.cartItemRepository = cartItemRepository;
        this.wishlistItemRepository = wishlistItemRepository;
        this.addressRepository = addressRepository;
        this.notificationRepository = notificationRepository;
        this.userRepository = userRepository;
        this.categoryRepository = categoryRepository;
        this.paymentRepository = paymentRepository;
        this.refundRepository = refundRepository;
        this.reviewRepository = reviewRepository;
        this.complaintRepository = complaintRepository;
        this.farmerOrderService = farmerOrderService;
        this.consumerOrderService = consumerOrderService;
        this.productMapper = productMapper;
    }

    @Override
    @Transactional(readOnly = true)
    public FarmerDashboardResponse getFarmerDashboard(UUID userId) {
        FarmerProfile farmer = farmerProfileRepository.findByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Farmer profile not found"));
        UUID farmerId = farmer.getId();

        long totalActiveProducts = productRepository.countByFarmerIdAndActiveTrue(farmerId);
        long approvedProducts = productRepository.countByFarmerIdAndApprovalStatusAndActiveTrue(
                farmerId, ApprovalStatus.APPROVED);
        long pendingProducts = productRepository.countByFarmerIdAndApprovalStatusAndActiveTrue(
                farmerId, ApprovalStatus.PENDING);
        long rejectedProducts = productRepository.countByFarmerIdAndApprovalStatusAndActiveTrue(
                farmerId, ApprovalStatus.REJECTED);

        long lowStockProducts = productRepository
                .countByFarmerIdAndActiveTrueAndAvailableQuantityGreaterThanAndAvailableQuantityLessThanEqual(
                        farmerId, BigDecimal.ZERO, LOW_STOCK_THRESHOLD);
        long outOfStockProducts = productRepository
                .countByFarmerIdAndActiveTrueAndAvailableQuantityLessThanEqual(farmerId, BigDecimal.ZERO);

        long totalOrders = farmerOrderRepository.countByFarmerId(farmerId);
        long pendingOrders = farmerOrderRepository.countByFarmerIdAndStatusIn(farmerId, FARMER_PENDING_STATUSES);
        long shippedOrders = farmerOrderRepository.countByFarmerIdAndStatusIn(farmerId, FARMER_SHIPPED_STATUSES);
        long deliveredOrders = farmerOrderRepository.countByFarmerIdAndStatusIn(
                farmerId, List.of(FarmerOrderStatus.DELIVERED));
        long cancelledOrRejectedOrders = farmerOrderRepository.countByFarmerIdAndStatusIn(
                farmerId, FARMER_CANCELLED_STATUSES);

        BigDecimal totalEarnings = farmerOrderRepository.sumTotalAmountByFarmerIdAndStatusIn(
                farmerId, List.of(FarmerOrderStatus.DELIVERED));
        BigDecimal pendingEarnings = farmerOrderRepository.sumTotalAmountByFarmerIdAndStatusIn(
                farmerId, FARMER_ACTIVE_EARNING_STATUSES);

        long unreadNotifications = notificationRepository.countByUserIdAndReadFalse(userId);
        List<FarmerOrderResponse> recentOrders = farmerOrderService
                .listMyOrders(userId, null, 0, 5, "createdAt", "desc")
                .content();
        List<ProductResponse> lowStockList = productRepository
                .findTop5ByFarmerIdAndActiveTrueAndAvailableQuantityLessThanEqualOrderByAvailableQuantityAsc(
                        farmerId, LOW_STOCK_THRESHOLD)
                .stream()
                .map(productMapper::toResponse)
                .toList();

        return new FarmerDashboardResponse(
                farmer.getApprovalStatus(),
                totalActiveProducts,
                approvedProducts,
                pendingProducts,
                rejectedProducts,
                lowStockProducts,
                outOfStockProducts,
                totalOrders,
                pendingOrders,
                shippedOrders,
                deliveredOrders,
                cancelledOrRejectedOrders,
                totalEarnings,
                pendingEarnings,
                unreadNotifications,
                recentOrders,
                lowStockList);
    }

    @Override
    @Transactional(readOnly = true)
    public ConsumerDashboardResponse getConsumerDashboard(UUID userId) {
        long totalOrders = orderRepository.countByUserId(userId);
        long activeOrders = orderRepository.countByUserIdAndStatus(userId, OrderStatus.PLACED);
        long completedOrders = orderRepository.countByUserIdAndStatus(userId, OrderStatus.COMPLETED);
        long cancelledOrders = orderRepository.countByUserIdAndStatus(userId, OrderStatus.CANCELLED);
        BigDecimal totalSpent = orderRepository.sumTotalSpentByUserId(userId, OrderStatus.CANCELLED);

        long cartItemCount = cartItemRepository.countByCartUserId(userId);
        long wishlistItemCount = wishlistItemRepository.countByWishlistUserId(userId);
        long savedAddressCount = addressRepository.countByUserId(userId);
        long openComplaints = complaintRepository.countByUserIdAndStatusIn(userId, OPEN_COMPLAINT_STATUSES);
        long unreadNotifications = notificationRepository.countByUserIdAndReadFalse(userId);

        List<OrderSummaryResponse> recentOrders = consumerOrderService
                .listMyOrders(userId, null, 0, 5)
                .content();

        return new ConsumerDashboardResponse(
                totalOrders,
                activeOrders,
                completedOrders,
                cancelledOrders,
                totalSpent,
                cartItemCount,
                wishlistItemCount,
                savedAddressCount,
                openComplaints,
                unreadNotifications,
                recentOrders);
    }

    @Override
    @Transactional(readOnly = true)
    public AdminDashboardResponse getAdminDashboard() {
        long totalUsers = userRepository.count();
        long totalFarmers = userRepository.countByRole(Role.FARMER);
        long totalConsumers = userRepository.countByRole(Role.CONSUMER);
        long blockedUsers = userRepository.countByStatus(AccountStatus.BLOCKED);

        long pendingFarmers = farmerProfileRepository.countByApprovalStatus(ApprovalStatus.PENDING);
        long approvedFarmers = farmerProfileRepository.countByApprovalStatus(ApprovalStatus.APPROVED);
        long pendingProducts = productRepository.countByApprovalStatusAndActiveTrue(ApprovalStatus.PENDING);
        long approvedProducts = productRepository.countByApprovalStatusAndActiveTrue(ApprovalStatus.APPROVED);
        long activeCategories = categoryRepository.countByActiveTrue();

        long totalOrders = orderRepository.count();
        long placedOrders = orderRepository.countByStatus(OrderStatus.PLACED);
        long completedOrders = orderRepository.countByStatus(OrderStatus.COMPLETED);
        long cancelledOrders = orderRepository.countByStatus(OrderStatus.CANCELLED);

        BigDecimal grossRevenue = paymentRepository.sumAmountByStatus(PaymentStatus.SUCCESS);
        BigDecimal totalRefunded = refundRepository.sumAmountByStatus(RefundStatus.PROCESSED);

        long visibleReviews = reviewRepository.countByStatus(ReviewStatus.VISIBLE);
        long openComplaints = complaintRepository.countByStatusIn(OPEN_COMPLAINT_STATUSES);

        return new AdminDashboardResponse(
                totalUsers,
                totalFarmers,
                totalConsumers,
                blockedUsers,
                pendingFarmers,
                approvedFarmers,
                pendingProducts,
                approvedProducts,
                activeCategories,
                totalOrders,
                placedOrders,
                completedOrders,
                cancelledOrders,
                grossRevenue,
                totalRefunded,
                visibleReviews,
                openComplaints);
    }
}
