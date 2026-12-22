package com.dawnguys.findtheatre.notification;

import com.dawnguys.findtheatre.common.BaseEntity;
import com.dawnguys.findtheatre.performance.Performance;
import com.dawnguys.findtheatre.user.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

@Getter
@Entity
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "notifications",
		uniqueConstraints = @UniqueConstraint(name = "uk_notifications_user_performance_type_target_date",
				columnNames = {"user_id", "performance_id", "type", "target_date"}),
		indexes = @Index(name = "idx_notifications_user_created_at_id", columnList = "user_id, created_at, id"))
public class Notification extends BaseEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "user_id", nullable = false, foreignKey = @ForeignKey(name = "fk_notifications_user"))
	@OnDelete(action = OnDeleteAction.CASCADE)
	private User user;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "performance_id", nullable = false,
			foreignKey = @ForeignKey(name = "fk_notifications_performance"))
	@OnDelete(action = OnDeleteAction.CASCADE)
	private Performance performance;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private NotificationType type;

	@Column(name = "target_date", nullable = false)
	private LocalDate targetDate;

	@Column(nullable = false)
	private String performanceName;

	@Column(nullable = false)
	private String message;

	@Column(name = "is_read", nullable = false)
	private boolean read;

	public Notification(User user, Performance performance, NotificationType type, LocalDate targetDate, String message) {
		this.user = user;
		this.performance = performance;
		this.type = type;
		this.targetDate = targetDate;
		this.performanceName = performance.getName();
		this.message = message;
	}

	public void markRead() {
		this.read = true;
	}
}
