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
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class NotificationDispatcher {

	private static final String UNREGISTERED = "UNREGISTERED";
	private static final int MAX_BATCH_SIZE = 1_000;
	private static final long MAX_TTL_SECONDS = Duration.ofDays(28).toSeconds();
	// 호출마다 연결 10초와 읽기 30초를 기다릴 수 있다. 단일 스케줄러에서 계속 시도하면 KOPIS와 정리가 밀린다.
	// 이미 커밋한 알림은 알림함에 남는다.
	private static final int MAX_CONSECUTIVE_FAILURES = 3;

	private final NotificationRepository notificationRepository;
	private final DeviceTokenRepository deviceTokenRepository;
	private final DeviceTokenSessionService deviceTokenSessionService;
	private final PushSender pushSender;
	private final Clock clock;
	private final String frontBaseUrl;
	private final int batchSize;

	public NotificationDispatcher(NotificationRepository notificationRepository, DeviceTokenRepository deviceTokenRepository,
			DeviceTokenSessionService deviceTokenSessionService, PushSender pushSender, Clock clock,
			@Value("${app.front-base-url}") String frontBaseUrl,
			@Value("${app.notification.dispatch-batch-size:1000}") int batchSize) {
		if (batchSize < 1 || batchSize > MAX_BATCH_SIZE) {
			throw new IllegalArgumentException("푸시 발송 묶음 크기는 1 이상 1000 이하여야 합니다.");
		}
		this.notificationRepository = notificationRepository;
		this.deviceTokenRepository = deviceTokenRepository;
		this.deviceTokenSessionService = deviceTokenSessionService;
		this.pushSender = pushSender;
		this.clock = clock;
		this.frontBaseUrl = frontBaseUrl.replaceFirst("/+$", "");
		this.batchSize = batchSize;
	}

	public void dispatch(List<Long> notificationIds) {
		int consecutiveFailures = 0;
		for (int start = 0; start < notificationIds.size(); start += batchSize) {
			int end = Math.min(start + batchSize, notificationIds.size());
			List<Long> batch = notificationIds.subList(start, end);
			BatchResult result;
			try {
				result = dispatchBatch(batch, consecutiveFailures);
			} catch (RuntimeException exception) {
				log.error("웹 푸시 대상 조회 실패 (알림 {}건)", batch.size(), exception);
				continue;
			}

			consecutiveFailures = result.consecutiveFailures();
			if (consecutiveFailures >= MAX_CONSECUTIVE_FAILURES) {
				int skipped = result.remainingInBatch() + notificationIds.size() - end;
				log.error("웹 푸시 발송 중단 (연속 실패: {}건, 건너뛴 알림: {}건)", consecutiveFailures, skipped);
				return;
			}
		}
	}

	private BatchResult dispatchBatch(List<Long> notificationIds, int consecutiveFailures) {
		List<PushNotification> notifications = notificationRepository.findForDispatch(notificationIds);
		if (notifications.isEmpty()) {
			return new BatchResult(consecutiveFailures, 0);
		}

		List<Long> userIds = notifications.stream().map(PushNotification::getUserId).distinct().toList();
		List<DeviceToken> tokens = deviceTokenRepository.findByUserIdIn(userIds);
		Map<Long, List<String>> tokensByUser = deviceTokenSessionService.keepConnected(tokens).stream()
				.collect(groupingBy(token -> token.getUser().getId(), mapping(DeviceToken::getToken, toList())));

		Set<String> unregisteredTokens = new HashSet<>();
		int remaining = notifications.size();
		for (PushNotification notification : notifications) {
			List<String> recipientTokens = tokensByUser.getOrDefault(notification.getUserId(), List.of());
			consecutiveFailures = switch (send(notification, recipientTokens, unregisteredTokens)) {
				case SUCCESS -> 0;
				case FAILED -> consecutiveFailures + 1;
				case SKIPPED -> consecutiveFailures;
			};
			remaining--;
			if (consecutiveFailures >= MAX_CONSECUTIVE_FAILURES) {
				break;
			}
		}
		deleteUnregisteredTokens(List.copyOf(unregisteredTokens));
		return new BatchResult(consecutiveFailures, remaining);
	}

	private void deleteUnregisteredTokens(List<String> tokens) {
		for (int start = 0; start < tokens.size(); start += batchSize) {
			List<String> batch = tokens.subList(start, Math.min(start + batchSize, tokens.size()));
			try {
				deviceTokenRepository.deleteByTokens(batch);
			} catch (RuntimeException exception) {
				log.error("웹 푸시 만료 토큰 삭제 실패 (토큰 {}개, 예외: {})",
						batch.size(), exception.getClass().getSimpleName());
			}
		}
	}

	private SendOutcome send(PushNotification notification, List<String> tokens, Set<String> unregisteredTokens) {
		List<String> registeredTokens = tokens.stream().filter(token -> !unregisteredTokens.contains(token)).toList();
		if (registeredTokens.isEmpty()) {
			return SendOutcome.SKIPPED;
		}
		SendOutcome outcome = SendOutcome.SKIPPED;
		try {
			long ttlSeconds = remainingSeconds(notification);
			if (ttlSeconds <= 0) {
				log.debug("만료된 웹 푸시 발송 생략 (알림 ID: {})", notification.getId());
				return SendOutcome.SKIPPED;
			}
			String performanceId = notification.getPerformanceId().toString();
			Map<String, String> data = Map.of(
					"type", notification.getNotificationType().name(),
					"performanceId", performanceId,
					"notificationId", notification.getId().toString());
			PushSender.Request request = new PushSender.Request(registeredTokens, notification.getPerformanceName(),
					notification.getMessage(), data, frontBaseUrl + "/detail/" + performanceId,
					Duration.ofSeconds(Math.min(ttlSeconds, MAX_TTL_SECONDS)));

			// 연속 실패는 발송기 호출에서 예외가 난 경우에만 센다.
			outcome = SendOutcome.FAILED;
			List<PushSender.Result> results = pushSender.send(request);
			outcome = SendOutcome.SUCCESS;
			for (PushSender.Result result : results) {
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
		return outcome;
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

	private record BatchResult(int consecutiveFailures, int remainingInBatch) {
	}

	private enum SendOutcome {
		SUCCESS, FAILED, SKIPPED
	}
}
