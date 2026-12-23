package com.dawnguys.findtheatre.notification;

import com.dawnguys.findtheatre.common.BaseEntity;
import com.dawnguys.findtheatre.user.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

@Getter
@Entity
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "device_tokens",
		uniqueConstraints = @UniqueConstraint(name = "uk_device_tokens_token", columnNames = "token"),
		indexes = @Index(name = "idx_device_tokens_user_registered_id",
				columnList = "user_id, last_registered_at, id"))
public class DeviceToken extends BaseEntity {

	public static final int MAX_TOKEN_LENGTH = 2048;

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "user_id", nullable = false, foreignKey = @ForeignKey(name = "fk_device_tokens_user"))
	@OnDelete(action = OnDeleteAction.CASCADE)
	private User user;

	@Column(nullable = false, length = MAX_TOKEN_LENGTH)
	private String token;

	@Column(nullable = false)
	private LocalDateTime lastRegisteredAt;
}
