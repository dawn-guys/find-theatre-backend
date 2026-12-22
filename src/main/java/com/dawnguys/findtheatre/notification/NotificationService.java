package com.dawnguys.findtheatre.notification;

import com.dawnguys.findtheatre.common.exception.BusinessException;
import com.dawnguys.findtheatre.common.exception.ErrorCode;
import com.dawnguys.findtheatre.notification.dto.NotificationResponse;
import com.dawnguys.findtheatre.notification.dto.UnreadCountResponse;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class NotificationService {

	private static final int RETENTION_DAYS = 90;
	private static final int MAX_NOTIFICATIONS = 200;

	private final NotificationRepository notificationRepository;
	private final Clock clock;

	@Transactional(readOnly = true)
	public List<NotificationResponse> getNotifications(Long userId) {
		return notificationRepository.findRecentByUserId(userId, recentCutoff(), PageRequest.of(0, MAX_NOTIFICATIONS));
	}

	@Transactional(readOnly = true)
	public UnreadCountResponse getUnreadCount(Long userId) {
		return new UnreadCountResponse(
				notificationRepository.countByUserIdAndReadFalseAndCreatedAtGreaterThanEqual(userId, recentCutoff()));
	}

	@Transactional
	public void markRead(Long userId, Long notificationId) {
		Notification notification = notificationRepository.findByIdAndUserId(notificationId, userId)
				.orElseThrow(() -> new BusinessException(ErrorCode.NOTIFICATION_NOT_FOUND));
		notification.markRead();
	}

	@Transactional
	public void markAllRead(Long userId) {
		notificationRepository.markAllReadByUserId(userId, LocalDateTime.now(clock));
	}

	private LocalDateTime recentCutoff() {
		return LocalDateTime.now(clock).minusDays(RETENTION_DAYS);
	}
}
