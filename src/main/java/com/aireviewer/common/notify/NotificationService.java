package com.aireviewer.common.notify;

import com.aireviewer.common.enums.NotificationType;
import com.aireviewer.common.error.ApiException;
import com.aireviewer.domain.Notification;
import com.aireviewer.domain.repository.NotificationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;

@Service
@RequiredArgsConstructor
public class NotificationService {

    private final NotificationRepository notificationRepository;

    @Transactional
    public void notify(Collection<Long> userIds, NotificationType type, String title, String message, String link) {
        for (Long userId : new LinkedHashSet<>(userIds)) {
            if (userId == null) {
                continue;
            }
            Notification n = new Notification();
            n.setUserId(userId);
            n.setType(type);
            n.setTitle(truncate(title, 200));
            n.setMessage(truncate(message, 1000));
            n.setLink(link);
            notificationRepository.save(n);
        }
    }

    @Transactional(readOnly = true)
    public List<Notification> list(Long userId) {
        return notificationRepository.findTop50ByUserIdOrderByCreatedAtDesc(userId);
    }

    @Transactional
    public void markRead(Long userId, Long notificationId) {
        Notification n = notificationRepository.findById(notificationId).orElseThrow(() -> ApiException.notFound("Notification"));
        if (!n.getUserId().equals(userId)) {
            throw ApiException.forbidden("Not your notification");
        }
        n.setRead(true);
    }

    @Transactional
    public void markAllRead(Long userId) {
        notificationRepository.findByUserIdAndReadFalse(userId).forEach(n -> n.setRead(true));
    }

    private static String truncate(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }
}
