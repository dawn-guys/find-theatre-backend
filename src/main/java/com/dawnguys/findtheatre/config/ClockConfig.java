package com.dawnguys.findtheatre.config;

import com.dawnguys.findtheatre.performance.PerformanceStatus;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * "오늘", "월 경계", "찜한 시각" 같은 날짜 계산의 기준 시계. 서버(JVM)의 기본 시간대가 무엇이든
 * 항상 KST로 계산하도록 존을 고정한다. 테스트는 이 빈을 고정 시계로 바꿔치기해 날짜를 통제한다.
 */
@Configuration
public class ClockConfig {

	@Bean
	public Clock clock() {
		return Clock.system(PerformanceStatus.ZONE);
	}
}
