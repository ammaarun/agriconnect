package com.agriconnect.backend.service.impl;

import com.agriconnect.backend.dto.AdminUserResponse;
import com.agriconnect.backend.dto.OrderSummaryResponse;
import com.agriconnect.backend.dto.PageResponse;
import com.agriconnect.backend.dto.PaymentResponse;
import com.agriconnect.backend.entity.Order;
import com.agriconnect.backend.entity.Payment;
import com.agriconnect.backend.entity.User;
import com.agriconnect.backend.enums.AccountStatus;
import com.agriconnect.backend.enums.OrderStatus;
import com.agriconnect.backend.enums.PaymentStatus;
import com.agriconnect.backend.enums.Role;
import com.agriconnect.backend.exception.InvalidStateException;
import com.agriconnect.backend.exception.ResourceNotFoundException;
import com.agriconnect.backend.mapper.OrderMapper;
import com.agriconnect.backend.mapper.PaymentMapper;
import com.agriconnect.backend.repository.FarmerOrderRepository;
import com.agriconnect.backend.repository.OrderRepository;
import com.agriconnect.backend.repository.PaymentRepository;
import com.agriconnect.backend.repository.UserRepository;
import com.agriconnect.backend.service.AdminMonitoringService;
import com.agriconnect.backend.util.PaginationUtil;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class AdminMonitoringServiceImpl implements AdminMonitoringService {

    private final UserRepository userRepository;
    private final OrderRepository orderRepository;
    private final FarmerOrderRepository farmerOrderRepository;
    private final PaymentRepository paymentRepository;
    private final OrderMapper orderMapper;
    private final PaymentMapper paymentMapper;

    public AdminMonitoringServiceImpl(UserRepository userRepository,
                                      OrderRepository orderRepository,
                                      FarmerOrderRepository farmerOrderRepository,
                                      PaymentRepository paymentRepository,
                                      OrderMapper orderMapper,
                                      PaymentMapper paymentMapper) {
        this.userRepository = userRepository;
        this.orderRepository = orderRepository;
        this.farmerOrderRepository = farmerOrderRepository;
        this.paymentRepository = paymentRepository;
        this.orderMapper = orderMapper;
        this.paymentMapper = paymentMapper;
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<AdminUserResponse> listUsers(Role role, AccountStatus status, int page, int size) {
        Pageable pageable = PageRequest.of(
                Math.max(page, 0),
                Math.min(Math.max(size, 1), PaginationUtil.MAX_PAGE_SIZE));

        Page<User> result;
        if (role != null && status != null) {
            result = userRepository.findByRoleAndStatusOrderByCreatedAtDesc(role, status, pageable);
        } else if (role != null) {
            result = userRepository.findByRoleOrderByCreatedAtDesc(role, pageable);
        } else if (status != null) {
            result = userRepository.findByStatusOrderByCreatedAtDesc(status, pageable);
        } else {
            result = userRepository.findAllByOrderByCreatedAtDesc(pageable);
        }

        return PageResponse.from(result.map(this::toAdminUserResponse));
    }

    @Override
    @Transactional
    public AdminUserResponse updateUserStatus(UUID targetUserId, AccountStatus status) {
        User user = userRepository.findById(targetUserId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        if (user.getRole() == Role.ADMIN) {
            throw new InvalidStateException("Cannot change status of an admin account");
        }
        user.setStatus(status);
        return toAdminUserResponse(userRepository.saveAndFlush(user));
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<OrderSummaryResponse> listOrders(OrderStatus status, int page, int size) {
        Pageable pageable = PageRequest.of(
                Math.max(page, 0),
                Math.min(Math.max(size, 1), PaginationUtil.MAX_PAGE_SIZE));

        Page<Order> result = (status == null)
                ? orderRepository.findAllByOrderByCreatedAtDesc(pageable)
                : orderRepository.findByStatusOrderByCreatedAtDesc(status, pageable);

        List<UUID> orderIds = result.getContent().stream().map(Order::getId).toList();
        Map<UUID, Integer> shipmentCounts = orderIds.isEmpty()
                ? Map.of()
                : farmerOrderRepository.findByOrderIdIn(orderIds).stream()
                        .collect(Collectors.groupingBy(
                                fo -> fo.getOrder().getId(),
                                Collectors.collectingAndThen(Collectors.counting(), Long::intValue)));

        return PageResponse.from(result.map(o ->
                orderMapper.toSummary(o, shipmentCounts.getOrDefault(o.getId(), 0))));
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<PaymentResponse> listPayments(PaymentStatus status, int page, int size) {
        Pageable pageable = PageRequest.of(
                Math.max(page, 0),
                Math.min(Math.max(size, 1), PaginationUtil.MAX_PAGE_SIZE));

        Page<Payment> result = (status == null)
                ? paymentRepository.findAllByOrderByCreatedAtDesc(pageable)
                : paymentRepository.findByStatusOrderByCreatedAtDesc(status, pageable);

        return PageResponse.from(result.map(p -> paymentMapper.toResponse(p, null)));
    }

    private AdminUserResponse toAdminUserResponse(User user) {
        return new AdminUserResponse(
                user.getId(),
                user.getFullName(),
                user.getEmail(),
                user.getPhone(),
                user.getRole(),
                user.getStatus(),
                user.getCreatedAt());
    }
}
