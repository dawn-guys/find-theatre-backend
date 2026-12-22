package com.dawnguys.findtheatre.notification;

import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NotificationSettingRepository extends JpaRepository<NotificationSetting, Long> {

	Optional<NotificationSetting> findByUserId(Long userId);

	// 같은 사용자의 첫 PUT이 동시에 들어와도 설정 한 행에 두 값을 함께 저장한다.
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(value = """
			insert into notification_settings (user_id, start_reminder, end_reminder, created_at, updated_at)
			values (:userId, :startReminder, :endReminder, :now, :now)
			on conflict (user_id) do update
			set start_reminder = excluded.start_reminder,
				end_reminder = excluded.end_reminder,
				updated_at = excluded.updated_at
			""", nativeQuery = true)
	void upsert(@Param("userId") Long userId, @Param("startReminder") boolean startReminder,
			@Param("endReminder") boolean endReminder, @Param("now") LocalDateTime now);
}
