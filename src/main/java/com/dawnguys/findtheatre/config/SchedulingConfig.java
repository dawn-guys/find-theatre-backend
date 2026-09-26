package com.dawnguys.findtheatre.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

// @Scheduled 빈(KopisSyncScheduler)은 dev·prod 프로필에서만 생성되므로 로컬에서는 실행되는 작업이 없다.
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
