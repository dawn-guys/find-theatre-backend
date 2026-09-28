package com.dawnguys.findtheatre.config;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.TemporalAccessor;
import java.util.Optional;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.auditing.DateTimeProvider;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

@Configuration
@EnableJpaAuditing(dateTimeProviderRef = "auditingDateTimeProvider")
public class JpaAuditingConfig {

	/**
	 * created_at/updated_at은 timestamp without time zone이고, 기본 제공자는 JVM 기본 시간대의
	 * LocalDateTime.now()를 쓴다. 그러면 서버 JVM이 UTC일 때 KST보다 9시간 이른 값이 저장되어
	 * 찜한 시각이 하루 전으로 보일 수 있다. 시계(ClockConfig)를 통해 항상 KST 벽시계로 기록한다.
	 */
	@Bean
	public DateTimeProvider auditingDateTimeProvider(Clock clock) {
		return () -> Optional.<TemporalAccessor>of(LocalDateTime.now(clock));
	}
}
