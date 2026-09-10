package com.dawnguys.findtheatre.stage;

import com.dawnguys.findtheatre.common.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import lombok.Getter;

@Getter
@Entity
public class Stage extends BaseEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	// TODO: Performance와의 연관관계를 매핑하세요.
	// TODO: Theatre와의 연관관계를 매핑하세요.
	// TODO: 공연 기간(시작일/종료일)을 표현할 필드를 추가하세요.
}
