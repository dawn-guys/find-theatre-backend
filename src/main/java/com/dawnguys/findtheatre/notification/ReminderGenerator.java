package com.dawnguys.findtheatre.notification;

import com.dawnguys.findtheatre.performance.PerformanceStatus;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Slf4j
@Service
public class ReminderGenerator {

	static final LocalTime DAILY_RUN_TIME = LocalTime.of(10, 0);

	private static final int MAX_ATTEMPTS = 2;

	private final ReminderWriter reminderWriter;
	private final NotificationDispatcher notificationDispatcher;
	private final Clock clock;
	private final TransactionTemplate transaction;

	public ReminderGenerator(ReminderWriter reminderWriter, NotificationDispatcher notificationDispatcher,
			Clock clock, PlatformTransactionManager transactionManager) {
		this.reminderWriter = reminderWriter;
		this.notificationDispatcher = notificationDispatcher;
		this.clock = clock;
		this.transaction = new TransactionTemplate(transactionManager);
		// 각 시도에 새 트랜잭션을 사용하고 커밋된 ID만 발송에 넘긴다.
		this.transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
	}

	public List<Long> generate() {
		Clock runClock = Clock.fixed(clock.instant(), PerformanceStatus.ZONE);
		LocalDate today = PerformanceStatus.today(runClock);
		LocalDate startDate = today.plusDays(1);
		LocalDate endDate = today.plusDays(3);
		LocalDateTime createdAt = LocalDateTime.now(runClock);
		// 찜 생성 시각은 한국 표준시 벽시계로 저장되어 보충 실행도 같은 날 10시를 기준으로 비교한다.
		LocalDateTime wishedBefore = today.atTime(DAILY_RUN_TIME);

		List<Long> createdIds = new ArrayList<>();
		createdIds.addAll(generateAndCommit(NotificationType.START_REMINDER,
				() -> reminderWriter.insertStartReminders(
						startDate, NotificationMessages.START_REMINDER, createdAt, wishedBefore)));
		createdIds.addAll(generateAndCommit(NotificationType.END_REMINDER,
				() -> reminderWriter.insertEndReminders(
						endDate, today, NotificationMessages.endReminder(endDate), createdAt, wishedBefore)));

		List<Long> committedIds = List.copyOf(createdIds);
		notificationDispatcher.dispatch(committedIds);
		return committedIds;
	}

	private List<Long> generateAndCommit(NotificationType type, Supplier<List<Long>> insert) {
		for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
			try {
				return transaction.execute(status -> insert.get());
			} catch (RuntimeException exception) {
				if (attempt < MAX_ATTEMPTS) {
					log.warn("공연 알림 생성 재시도 (종류: {})", type, exception);
				} else {
					log.error("공연 알림 생성 실패 (종류: {})", type, exception);
				}
			}
		}
		return List.of();
	}
}
