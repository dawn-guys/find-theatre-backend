package com.dawnguys.findtheatre.wishlist;

import com.dawnguys.findtheatre.common.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;

@Getter
@Entity
@Table(name = "wishlists")
public class Wishlist extends BaseEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	// TODO: User와의 연관관계를 매핑하세요.
	// TODO: Performance와의 연관관계를 매핑하세요.
	// TODO: 같은 사용자가 같은 공연을 중복으로 찜할 수 없어야 합니다.
	//       이를 DB 레벨에서 보장하려면 무엇이 필요할까요?
}
