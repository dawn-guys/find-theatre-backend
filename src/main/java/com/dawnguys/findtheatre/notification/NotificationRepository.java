package com.dawnguys.findtheatre.notification;

import com.dawnguys.findtheatre.notification.dto.NotificationResponse;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

	@Query("""
			select new com.dawnguys.findtheatre.notification.dto.NotificationResponse(
					n.id, n.type, n.performance.id, n.performanceName, n.message, n.read, n.createdAt)
			from Notification n
			where n.user.id = :userId and n.createdAt >= :since
			order by n.createdAt desc, n.id desc
			""")
	List<NotificationResponse> findRecentByUserId(@Param("userId") Long userId,
			@Param("since") LocalDateTime since, Pageable pageable);

	long countByUserIdAndReadFalseAndCreatedAtGreaterThanEqual(Long userId, LocalDateTime since);

	Optional<Notification> findByIdAndUserId(Long id, Long userId);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			update Notification n set n.read = true, n.updatedAt = :updatedAt
			where n.user.id = :userId and n.read = false
			""")
	void markAllReadByUserId(@Param("userId") Long userId, @Param("updatedAt") LocalDateTime updatedAt);

	// 공연명이 없는 후보를 제외해 알림의 NOT NULL 제약으로 같은 종류의 생성 트랜잭션이 롤백되는 일을 막는다.
	@Query("""
			select w.user.id as userId, p.id as performanceId, p.name as performanceName
			from Wishlist w join w.performance p
			where p.startDate = :date and p.name is not null
				and not exists (
					select 1 from NotificationSetting s where s.user.id = w.user.id and s.startReminder = false
				)
			""")
	List<ReminderCandidate> findStartReminderCandidates(@Param("date") LocalDate date);

	@Query("""
			select w.user.id as userId, p.id as performanceId, p.name as performanceName
			from Wishlist w join w.performance p
			where p.endDate = :date and p.name is not null and coalesce(p.openRun, false) = false
				and not exists (
					select 1 from NotificationSetting s where s.user.id = w.user.id and s.endReminder = false
				)
			""")
	List<ReminderCandidate> findEndReminderCandidates(@Param("date") LocalDate date);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from Notification n where n.createdAt < :cutoff")
	int deleteCreatedBefore(@Param("cutoff") LocalDateTime cutoff);

	interface ReminderCandidate {
		Long getUserId();

		Long getPerformanceId();

		String getPerformanceName();
	}
}
