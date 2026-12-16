package com.agriconnect.backend.service;

import com.agriconnect.backend.dto.MessageResponse;
import com.agriconnect.backend.dto.NotificationResponse;
import com.agriconnect.backend.dto.PageResponse;
import com.agriconnect.backend.dto.UnreadCountResponse;
import com.agriconnect.backend.entity.User;
import com.agriconnect.backend.enums.NotificationType;

import java.util.UUID;

public interface NotificationService {

    void notify(User user, NotificationType type, String title, String message, UUID referenceId);

    PageResponse<NotificationResponse> listMyNotifications(UUID userId, Boolean unreadOnly, int page, int size);

    UnreadCountResponse getUnreadCount(UUID userId);

    NotificationResponse markAsRead(UUID userId, UUID notificationId);

    MessageResponse markAllAsRead(UUID userId);
}
