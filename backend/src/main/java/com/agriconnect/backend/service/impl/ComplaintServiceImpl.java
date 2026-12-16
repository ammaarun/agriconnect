package com.agriconnect.backend.service.impl;

import com.agriconnect.backend.dto.ComplaintResponse;
import com.agriconnect.backend.dto.CreateComplaintRequest;
import com.agriconnect.backend.dto.PageResponse;
import com.agriconnect.backend.dto.ResolveComplaintRequest;
import com.agriconnect.backend.entity.Complaint;
import com.agriconnect.backend.entity.Order;
import com.agriconnect.backend.entity.User;
import com.agriconnect.backend.enums.ComplaintStatus;
import com.agriconnect.backend.enums.NotificationType;
import com.agriconnect.backend.exception.ResourceNotFoundException;
import com.agriconnect.backend.mapper.ComplaintMapper;
import com.agriconnect.backend.repository.ComplaintRepository;
import com.agriconnect.backend.repository.OrderRepository;
import com.agriconnect.backend.repository.UserRepository;
import com.agriconnect.backend.service.ComplaintService;
import com.agriconnect.backend.service.NotificationService;
import com.agriconnect.backend.util.PaginationUtil;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Service
public class ComplaintServiceImpl implements ComplaintService {

    private final ComplaintRepository complaintRepository;
    private final UserRepository userRepository;
    private final OrderRepository orderRepository;
    private final ComplaintMapper complaintMapper;
    private final NotificationService notificationService;

    public ComplaintServiceImpl(ComplaintRepository complaintRepository,
                                UserRepository userRepository,
                                OrderRepository orderRepository,
                                ComplaintMapper complaintMapper,
                                NotificationService notificationService) {
        this.complaintRepository = complaintRepository;
        this.userRepository = userRepository;
        this.orderRepository = orderRepository;
        this.complaintMapper = complaintMapper;
        this.notificationService = notificationService;
    }

    @Override
    @Transactional
    public ComplaintResponse create(UUID userId, CreateComplaintRequest request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        Order order = null;
        if (request.orderId() != null) {
            order = orderRepository.findWithUserById(request.orderId())
                    .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
            if (!order.getUser().getId().equals(userId)) {
                throw new AccessDeniedException("You do not own this order");
            }
        }

        Complaint complaint = new Complaint();
        complaint.setUser(user);
        complaint.setOrder(order);
        complaint.setSubject(request.subject().trim());
        complaint.setDescription(request.description().trim());
        complaint.setStatus(ComplaintStatus.OPEN);

        return complaintMapper.toResponse(complaintRepository.saveAndFlush(complaint));
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<ComplaintResponse> listMyComplaints(UUID userId, int page, int size) {
        Pageable pageable = PageRequest.of(
                Math.max(page, 0),
                Math.min(Math.max(size, 1), PaginationUtil.MAX_PAGE_SIZE));

        return PageResponse.from(complaintRepository.findByUserIdOrderByCreatedAtDesc(userId, pageable)
                .map(complaintMapper::toResponse));
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<ComplaintResponse> listAdminComplaints(ComplaintStatus status, int page, int size) {
        Pageable pageable = PageRequest.of(
                Math.max(page, 0),
                Math.min(Math.max(size, 1), PaginationUtil.MAX_PAGE_SIZE));

        Page<Complaint> result = (status == null)
                ? complaintRepository.findAllByOrderByCreatedAtDesc(pageable)
                : complaintRepository.findByStatusOrderByCreatedAtDesc(status, pageable);

        return PageResponse.from(result.map(complaintMapper::toResponse));
    }

    @Override
    @Transactional
    public ComplaintResponse resolve(UUID adminUserId, UUID complaintId, ResolveComplaintRequest request) {
        Complaint complaint = complaintRepository.findWithDetailsById(complaintId)
                .orElseThrow(() -> new ResourceNotFoundException("Complaint not found"));
        User admin = userRepository.findById(adminUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Admin user not found"));

        complaint.setStatus(request.status());
        complaint.setAdminResponse(request.adminResponse().trim());
        complaint.setResolvedBy(admin);
        if (request.status() == ComplaintStatus.RESOLVED || request.status() == ComplaintStatus.CLOSED) {
            complaint.setResolvedAt(Instant.now());
        }

        Complaint saved = complaintRepository.saveAndFlush(complaint);
        notificationService.notify(
                saved.getUser(),
                NotificationType.GENERAL,
                "Complaint Update",
                "Your complaint '" + saved.getSubject() + "' is now " + saved.getStatus() + ".",
                saved.getId());

        return complaintMapper.toResponse(saved);
    }
}
