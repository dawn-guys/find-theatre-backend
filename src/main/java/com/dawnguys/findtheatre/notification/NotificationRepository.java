package com.dawnguys.findtheatre.notification;

import com.dawnguys.findtheatre.notification.dto.NotificationResponse;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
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

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from Notification n where n.createdAt < :cutoff")
	int deleteCreatedBefore(@Param("cutoff") LocalDateTime cutoff);

	@Query("""
			select n.id as id, n.user.id as userId, n.performance.id as performanceId,
				n.performanceName as performanceName, n.message as message, n.type as notificationType,
				n.targetDate as targetDate
			from Notification n
			where n.id in :ids
			order by n.user.id, n.id
			""")
	List<PushNotification> findForDispatch(@Param("ids") Collection<Long> ids);

	interface PushNotification {
		Long getId();

		Long getUserId();

		Long getPerformanceId();

		String getPerformanceName();

		String getMessage();

		NotificationType getNotificationType();

		LocalDate getTargetDate();
	}
}
