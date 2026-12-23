package com.dawnguys.findtheatre.notification;

import com.dawnguys.findtheatre.performance.PerformanceStatus;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.function.IntSupplier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Slf4j
@Service
public class NotificationCleanupService {

	// refresh 토큰 유효 기간(14일)과 맞춘다. 그보다 오래 갱신되지 않은 기기는 세션이 끝났고 마지막 로그인 기록도 만료돼 판정할 수 없다.
	static final int TOKEN_RETENTION_DAYS = 14;

	private static final int NOTIFICATION_RETENTION_DAYS = 90;
	private static final int MAX_TOKEN_PAGE_SIZE = 1_000;

	private final NotificationRepository notificationRepository;
	private final DeviceTokenRepository deviceTokenRepository;
	private final DeviceTokenSessionService deviceTokenSessionService;
	private final PageRequest tokenPage;
	private final Clock clock;
	private final TransactionTemplate transaction;

	public NotificationCleanupService(NotificationRepository notificationRepository,
			DeviceTokenRepository deviceTokenRepository, DeviceTokenSessionService deviceTokenSessionService,
			Clock clock, PlatformTransactionManager transactionManager,
			@Value("${app.notification.token-cleanup-page-size:1000}") int tokenPageSize) {
		if (tokenPageSize < 1 || tokenPageSize > MAX_TOKEN_PAGE_SIZE) {
			throw new IllegalArgumentException("기기 토큰 정리 묶음 크기는 1 이상 1000 이하여야 합니다.");
		}
		this.notificationRepository = notificationRepository;
		this.deviceTokenRepository = deviceTokenRepository;
		this.deviceTokenSessionService = deviceTokenSessionService;
		this.tokenPage = PageRequest.of(0, tokenPageSize);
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
		try {
			deleteDisconnectedTokens();
		} catch (RuntimeException exception) {
			log.error("로그인이 끊긴 기기 토큰 정리 실패", exception);
		}
		return deletedNotifications;
	}

	private void deleteDisconnectedTokens() {
		long lastId = 0;
		List<DeviceToken> tokens;
		do {
			tokens = deviceTokenRepository.findByIdGreaterThanOrderByIdAsc(lastId, tokenPage);
			if (tokens.isEmpty()) {
				return;
			}
			deviceTokenSessionService.keepConnected(tokens);
			lastId = tokens.getLast().getId();
		} while (tokens.size() == tokenPage.getPageSize());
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
