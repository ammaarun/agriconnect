package com.agriconnect.backend.controller;

import com.agriconnect.backend.dto.MessageResponse;
import com.agriconnect.backend.dto.NotificationResponse;
import com.agriconnect.backend.dto.PageResponse;
import com.agriconnect.backend.dto.UnreadCountResponse;
import com.agriconnect.backend.service.NotificationService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

// Any authenticated user (consumer, farmer, or admin) manages their own notifications.
@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @GetMapping
    public PageResponse<NotificationResponse> listMyNotifications(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) Boolean unreadOnly,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return notificationService.listMyNotifications(
                UUID.fromString(jwt.getSubject()), unreadOnly, page, size);
    }

    @GetMapping("/unread-count")
    public UnreadCountResponse getUnreadCount(@AuthenticationPrincipal Jwt jwt) {
        return notificationService.getUnreadCount(UUID.fromString(jwt.getSubject()));
    }

    @PatchMapping("/{id}/read")
    public NotificationResponse markAsRead(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return notificationService.markAsRead(UUID.fromString(jwt.getSubject()), id);
    }

    @PatchMapping("/read-all")
    public MessageResponse markAllAsRead(@AuthenticationPrincipal Jwt jwt) {
        return notificationService.markAllAsRead(UUID.fromString(jwt.getSubject()));
    }
}
