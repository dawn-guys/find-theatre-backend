package com.dawnguys.findtheatre.notification;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ReminderWriter {

	// 후보를 읽어 온 뒤 탈퇴나 공연 삭제가 끼어드는 구간을 줄이도록 조회와 저장을 한 문장으로 실행한다.
	private static final String INSERT_REMINDERS = """
			insert into notifications
				(user_id, performance_id, type, target_date, performance_name, message, is_read, created_at, updated_at)
			select w.user_id, p.id, :type, :targetDate, p.name, :message, false, :createdAt, :createdAt
			from wishlists w
			join performances p on p.id = w.performance_id
			where p.name is not null
				and w.created_at < :wishedBefore
			""";

	private static final String SKIP_DUPLICATES = """
			on conflict (user_id, performance_id, type, target_date) do nothing
			returning id
			""";

	private final JdbcClient jdbcClient;

	public List<Long> insertStartReminders(LocalDate targetDate, String message, LocalDateTime createdAt,
			LocalDateTime wishedBefore) {
		String sql = INSERT_REMINDERS + """
				and p.start_date = :targetDate
				and not exists (
					select 1 from notification_settings s where s.user_id = w.user_id and s.start_reminder = false
				)
				""" + SKIP_DUPLICATES;
		return prepareInsert(sql, NotificationType.START_REMINDER, targetDate, message, createdAt, wishedBefore)
				.query(Long.class)
				.list();
	}

	public List<Long> insertEndReminders(LocalDate targetDate, LocalDate today, String message, LocalDateTime createdAt,
			LocalDateTime wishedBefore) {
		String sql = INSERT_REMINDERS + """
				and p.end_date = :targetDate
				and (p.start_date is null or p.start_date <= :today)
				and coalesce(p.open_run, false) = false
				and not exists (
					select 1 from notification_settings s where s.user_id = w.user_id and s.end_reminder = false
				)
				""" + SKIP_DUPLICATES;
		return prepareInsert(sql, NotificationType.END_REMINDER, targetDate, message, createdAt, wishedBefore)
				.param("today", today)
				.query(Long.class)
				.list();
	}

	private JdbcClient.StatementSpec prepareInsert(String sql, NotificationType type, LocalDate targetDate, String message,
			LocalDateTime createdAt, LocalDateTime wishedBefore) {
		return jdbcClient.sql(sql)
				.param("type", type.name())
				.param("targetDate", targetDate)
				.param("message", message)
				.param("createdAt", createdAt)
				.param("wishedBefore", wishedBefore);
	}
}
