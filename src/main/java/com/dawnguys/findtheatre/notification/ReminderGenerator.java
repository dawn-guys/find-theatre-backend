package com.dawnguys.findtheatre.notification;

import com.dawnguys.findtheatre.notification.NotificationRepository.ReminderCandidate;
import com.dawnguys.findtheatre.performance.PerformanceStatus;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Slf4j
@Service
public class ReminderGenerator {

	private final NotificationRepository notificationRepository;
	private final NotificationDispatcher notificationDispatcher;
	private final JdbcClient jdbcClient;
	private final Clock clock;
	private final TransactionTemplate transaction;

	public ReminderGenerator(NotificationRepository notificationRepository, NotificationDispatcher notificationDispatcher,
			JdbcClient jdbcClient, Clock clock, PlatformTransactionManager transactionManager) {
		this.notificationRepository = notificationRepository;
		this.notificationDispatcher = notificationDispatcher;
		this.jdbcClient = jdbcClient;
		this.clock = clock;
		this.transaction = new TransactionTemplate(transactionManager);
		// 알림 종류별로 커밋을 마친 뒤 이번에 저장한 ID를 발송에 넘긴다.
		this.transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
	}

	public List<Long> generate() {
		Clock runClock = Clock.fixed(clock.instant(), PerformanceStatus.ZONE);
		LocalDate today = PerformanceStatus.today(runClock);
		LocalDate endDate = today.plusDays(3);
		LocalDateTime createdAt = LocalDateTime.now(runClock);

		List<Long> createdIds = new ArrayList<>();
		createdIds.addAll(generateAndCommit(NotificationType.START_REMINDER, NotificationMessages.START_REMINDER, createdAt,
				() -> notificationRepository.findStartReminderCandidates(today.plusDays(1))));
		createdIds.addAll(generateAndCommit(NotificationType.END_REMINDER, NotificationMessages.endReminder(endDate),
				createdAt, () -> notificationRepository.findEndReminderCandidates(endDate)));

		List<Long> committedIds = List.copyOf(createdIds);
		notificationDispatcher.dispatch(committedIds);
		return committedIds;
	}

	private List<Long> generateAndCommit(NotificationType type, String message, LocalDateTime createdAt,
			Supplier<List<ReminderCandidate>> candidates) {
		try {
			return transaction.execute(status -> {
				List<Long> createdIds = new ArrayList<>();
				for (ReminderCandidate candidate : candidates.get()) {
					jdbcClient.sql("""
							insert into notifications
								(user_id, performance_id, type, performance_name, message, is_read, created_at, updated_at)
							values (:userId, :performanceId, :type, :performanceName, :message, false, :createdAt, :createdAt)
							on conflict (user_id, performance_id, type) do nothing
							returning id
							""")
							.param("userId", candidate.getUserId())
							.param("performanceId", candidate.getPerformanceId())
							.param("type", type.name())
							.param("performanceName", candidate.getPerformanceName())
							.param("message", message)
							.param("createdAt", createdAt)
							.query(Long.class)
							.optional()
							.ifPresent(createdIds::add);
				}
				return createdIds;
			});
		} catch (RuntimeException exception) {
			log.error("공연 알림 생성 실패 (종류: {})", type, exception);
			return List.of();
		}
	}
}
