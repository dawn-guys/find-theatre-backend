package com.dawnguys.findtheatre.notification;

import com.dawnguys.findtheatre.performance.PerformanceStatus;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.function.IntSupplier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Slf4j
@Service
public class NotificationCleanupService {

	private static final int NOTIFICATION_RETENTION_DAYS = 90;
	private static final int TOKEN_RETENTION_DAYS = 60;

	private final NotificationRepository notificationRepository;
	private final DeviceTokenRepository deviceTokenRepository;
	private final Clock clock;
	private final TransactionTemplate transaction;

	public NotificationCleanupService(NotificationRepository notificationRepository,
			DeviceTokenRepository deviceTokenRepository, Clock clock, PlatformTransactionManager transactionManager) {
		this.notificationRepository = notificationRepository;
		this.deviceTokenRepository = deviceTokenRepository;
		this.clock = clock;
		this.transaction = new TransactionTemplate(transactionManager);
		this.transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
	}

	/** 알림과 기기 토큰을 정리하고 삭제된 알림 수를 반환한다. */
	public int deleteExpiredNotifications() {
		LocalDateTime now = LocalDateTime.now(clock.withZone(PerformanceStatus.ZONE));
		int deletedNotifications = deleteExpired("공연 알림",
				() -> notificationRepository.deleteCreatedBefore(now.minusDays(NOTIFICATION_RETENTION_DAYS)));
		deleteExpired("기기 토큰",
				() -> deviceTokenRepository.deleteLastRegisteredBefore(now.minusDays(TOKEN_RETENTION_DAYS)));
		return deletedNotifications;
	}

	private int deleteExpired(String target, IntSupplier delete) {
		try {
			return transaction.execute(status -> delete.getAsInt());
		} catch (RuntimeException exception) {
			log.error("{} 정리 실패", target, exception);
			return 0;
		}
	}
}
