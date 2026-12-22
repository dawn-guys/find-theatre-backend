package com.dawnguys.findtheatre.notification;

import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.mapping;
import static java.util.stream.Collectors.toList;

import com.dawnguys.findtheatre.notification.NotificationRepository.PushNotification;
import com.dawnguys.findtheatre.performance.PerformanceStatus;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class NotificationDispatcher {

	private static final String UNREGISTERED = "UNREGISTERED";
	private static final int MAX_BATCH_SIZE = 1_000;
	private static final long MAX_TTL_SECONDS = Duration.ofDays(28).toSeconds();

	private final NotificationRepository notificationRepository;
	private final DeviceTokenRepository deviceTokenRepository;
	private final PushSender pushSender;
	private final Clock clock;
	private final String frontBaseUrl;
	private final int batchSize;

	public NotificationDispatcher(NotificationRepository notificationRepository, DeviceTokenRepository deviceTokenRepository,
			PushSender pushSender, Clock clock, @Value("${app.front-base-url}") String frontBaseUrl,
			@Value("${app.notification.dispatch-batch-size:1000}") int batchSize) {
		if (batchSize < 1 || batchSize > MAX_BATCH_SIZE) {
			throw new IllegalArgumentException("푸시 발송 묶음 크기는 1 이상 1000 이하여야 합니다.");
		}
		this.notificationRepository = notificationRepository;
		this.deviceTokenRepository = deviceTokenRepository;
		this.pushSender = pushSender;
		this.clock = clock;
		this.frontBaseUrl = frontBaseUrl.replaceFirst("/+$", "");
		this.batchSize = batchSize;
	}

	public void dispatch(List<Long> notificationIds) {
		forEachBatch(notificationIds, this::dispatchBatch, "웹 푸시 대상 조회 실패 (알림 {}건)");
	}

	private void dispatchBatch(List<Long> notificationIds) {
		List<PushNotification> notifications = notificationRepository.findForDispatch(notificationIds);
		if (notifications.isEmpty()) {
			return;
		}

		List<Long> userIds = notifications.stream().map(PushNotification::getUserId).distinct().toList();
		Map<Long, List<String>> tokensByUser = deviceTokenRepository.findByUserIdIn(userIds).stream()
				.collect(groupingBy(token -> token.getUser().getId(), mapping(DeviceToken::getToken, toList())));

		Set<String> unregisteredTokens = new HashSet<>();
		for (PushNotification notification : notifications) {
			List<String> tokens = tokensByUser.getOrDefault(notification.getUserId(), List.of());
			send(notification, tokens, unregisteredTokens);
		}
		forEachBatch(List.copyOf(unregisteredTokens), deviceTokenRepository::deleteByTokens,
				"웹 푸시 만료 토큰 삭제 실패 (토큰 {}개)");
	}

	// 조회와 삭제 모두 한 쿼리에 넘기는 바인드 파라미터 수를 제한한다.
	private <T> void forEachBatch(List<T> items, Consumer<List<T>> process, String failureMessage) {
		for (int start = 0; start < items.size(); start += batchSize) {
			List<T> batch = items.subList(start, Math.min(start + batchSize, items.size()));
			try {
				process.accept(batch);
			} catch (RuntimeException exception) {
				log.error(failureMessage, batch.size(), exception);
			}
		}
	}

	private void send(PushNotification notification, List<String> tokens, Set<String> unregisteredTokens) {
		List<String> registeredTokens = tokens.stream().filter(token -> !unregisteredTokens.contains(token)).toList();
		if (registeredTokens.isEmpty()) {
			return;
		}
		try {
			long ttlSeconds = remainingSeconds(notification);
			if (ttlSeconds <= 0) {
				log.debug("만료된 웹 푸시 발송 생략 (알림 ID: {})", notification.getId());
				return;
			}
			String performanceId = notification.getPerformanceId().toString();
			Map<String, String> data = Map.of(
					"type", notification.getNotificationType().name(),
					"performanceId", performanceId,
					"notificationId", notification.getId().toString());
			PushSender.Request request = new PushSender.Request(registeredTokens, notification.getPerformanceName(),
					notification.getMessage(), data, frontBaseUrl + "/detail/" + performanceId,
					Duration.ofSeconds(Math.min(ttlSeconds, MAX_TTL_SECONDS)));

			for (PushSender.Result result : pushSender.send(request)) {
				if (UNREGISTERED.equals(result.errorCode())) {
					unregisteredTokens.add(result.token());
				} else if (!result.succeeded()) {
					log.warn("웹 푸시 토큰 발송 실패 (알림 ID: {}, 토큰: {}, 오류 코드: {})",
							notification.getId(), tokenPrefix(result.token()), result.errorCode());
				}
			}
		} catch (RuntimeException exception) {
			// FCM 오류 코드와 상태로 만든 메시지만 기록하고, 다른 예외는 종류만 남긴다.
			String detail = exception instanceof PushSendException pushFailure
					? pushFailure.getMessage() : exception.getClass().getSimpleName();
			log.error("웹 푸시 발송 실패 (알림 ID: {}, 사용자 ID: {}, 예외: {})",
					notification.getId(), notification.getUserId(), detail);
		}
	}

	private long remainingSeconds(PushNotification notification) {
		LocalDate targetDate = notification.getTargetDate();
		LocalDate expiryDate = switch (notification.getNotificationType()) {
			case START_REMINDER -> targetDate;
			case END_REMINDER -> targetDate.plusDays(1);
		};
		Instant expiresAt = expiryDate.atStartOfDay(PerformanceStatus.ZONE).toInstant();
		return Duration.between(clock.instant(), expiresAt).toSeconds();
	}

	private String tokenPrefix(String token) {
		int visible = Math.max(0, Math.min(8, token.length() - 1));
		return token.substring(0, visible) + "…";
	}
}
