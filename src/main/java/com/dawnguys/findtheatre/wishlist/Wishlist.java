package com.dawnguys.findtheatre.wishlist;

import com.dawnguys.findtheatre.common.BaseEntity;
import com.dawnguys.findtheatre.performance.Performance;
import com.dawnguys.findtheatre.user.User;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "wishlists", uniqueConstraints = @UniqueConstraint(
		name = "uk_wishlists_user_performance",
		columnNames = {"user_id", "performance_id"}))
public class Wishlist extends BaseEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "user_id", nullable = false, foreignKey = @ForeignKey(name = "fk_wishlists_user"))
	private User user;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "performance_id", nullable = false,
			foreignKey = @ForeignKey(name = "fk_wishlists_performance"))
	private Performance performance;

	public Wishlist(User user, Performance performance) {
		this.user = user;
		this.performance = performance;
	}
}
