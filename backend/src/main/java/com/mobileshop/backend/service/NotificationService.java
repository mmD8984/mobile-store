package com.mobileshop.backend.service;

import com.mobileshop.backend.entity.User;
import com.mobileshop.backend.entity.UserNotification;
import com.mobileshop.backend.exception.AppException;
import com.mobileshop.backend.repository.UserNotificationRepository;
import com.mobileshop.backend.security.StoreScopeGuard;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

/**
 * CN 25, CN 29: Quản lý Thông báo người dùng trong ứng dụng.
 */
@Service
@RequiredArgsConstructor
public class NotificationService {

    private final UserNotificationRepository userNotificationRepository;
    private final StoreScopeGuard storeScopeGuard;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class NotificationListDto {
        private long unreadCount;
        private List<UserNotification> items;
    }

    @Transactional(readOnly = true)
    public NotificationListDto getMyNotifications(User currentUser) {
        storeScopeGuard.requireAuthenticated(currentUser);
        List<UserNotification> list = userNotificationRepository
                .findTop50ByUserIdOrderByCreatedAtDesc(currentUser.getId());
        long unread = userNotificationRepository.countByUserIdAndIsReadFalse(currentUser.getId());
        return NotificationListDto.builder()
                .unreadCount(unread)
                .items(list)
                .build();
    }

    @Transactional
    public void markAsRead(User currentUser, Long notificationId) {
        storeScopeGuard.requireAuthenticated(currentUser);
        UserNotification notif = userNotificationRepository.findById(notificationId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "Không tìm thấy thông báo."));
        if (!currentUser.getId().equals(notif.getUserId())) {
            throw new AppException(HttpStatus.FORBIDDEN, "Bạn không có quyền truy cập thông báo này.");
        }
        if (!Boolean.TRUE.equals(notif.getIsRead())) {
            notif.setIsRead(true);
            notif.setReadAt(Instant.now());
            userNotificationRepository.save(notif);
        }
    }

    @Transactional
    public void markAllAsRead(User currentUser) {
        storeScopeGuard.requireAuthenticated(currentUser);
        List<UserNotification> unreadList = userNotificationRepository
                .findByUserIdAndIsReadFalse(currentUser.getId());
        Instant now = Instant.now();
        for (UserNotification n : unreadList) {
            n.setIsRead(true);
            n.setReadAt(now);
        }
        if (!unreadList.isEmpty()) {
            userNotificationRepository.saveAll(unreadList);
        }
    }

    @Transactional
    public void sendUserNotification(
            Long userId,
            String notificationType,
            String title,
            String body,
            String deepLinkUrl
    ) {
        if (userId == null) {
            return;
        }
        userNotificationRepository.save(UserNotification.builder()
                .userId(userId)
                .notificationType(notificationType)
                .title(title)
                .body(body)
                .deepLinkUrl(deepLinkUrl)
                .isRead(false)
                .build());
    }
}
