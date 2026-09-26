package com.dawnguys.findtheatre.external.kopis;

import com.dawnguys.findtheatre.performance.PerformanceStatus;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 개발·운영 서버에서 매일 새벽 KOPIS 공연 데이터를 동기화한다.
 *
 * <p>dev·prod 프로필에서만 빈이 만들어져 로컬에서 앱을 띄울 때는 KOPIS를 호출하지 않는다(로컬 적재는 kopis-import).
 * 서버 시간대가 UTC라서 cron 시각은 Asia/Seoul 기준으로 해석하게 명시한다.
 * dev·prod가 같은 KOPIS 키를 쓰므로 실행 시각을 나눈다(prod 04:00 기본값, dev 06:00은 application-dev.yml).
 */
@Slf4j
@Component
@Profile({"dev", "prod"})
@RequiredArgsConstructor
public class KopisSyncScheduler {

    static final int PAST_DAYS = 30;
    static final int FUTURE_DAYS = 89;
    static final int CHANGED_WITHIN_DAYS = 7;
    // 새 작업을 시작하지 않는 한도. 보통 prod(04:00)가 dev(06:00) 시작 전에 끝나게 한다.
    static final Duration TIME_LIMIT = Duration.ofMinutes(110);

    private final KopisPerformanceSyncService kopisPerformanceSyncService;

    @Scheduled(cron = "${kopis.sync.cron:0 0 4 * * *}", zone = "Asia/Seoul")
    public void syncDaily() {
        syncDaily(PerformanceStatus.today(), Clock.systemUTC());
    }

    KopisSyncResult syncDaily(LocalDate today, Clock clock) {
        KopisSyncRequest request = KopisSyncRequest.daily(
                today.minusDays(PAST_DAYS),
                today.plusDays(FUTURE_DAYS),
                today.minusDays(CHANGED_WITHIN_DAYS),
                today,
                KopisSyncDeadline.after(clock, TIME_LIMIT));
        long startedAt = System.nanoTime();

        KopisSyncResult result = kopisPerformanceSyncService.sync(request);

        long elapsedMinutes = Duration.ofNanos(System.nanoTime() - startedAt).toMinutes();
        switch (result.status()) {
            case SUCCESS -> log.info("KOPIS 일일 동기화 완료 - 상태: SUCCESS, 소요: {}분", elapsedMinutes);
            case PARTIAL -> log.warn("KOPIS 일일 동기화 일부 실패 - 상태: PARTIAL, 소요: {}분, 실패: {}건, 페이지 상한: {}",
                    elapsedMinutes, result.failed(), result.pageLimits());
            case ABORTED -> log.error("KOPIS 일일 동기화 중단 - 상태: ABORTED, 소요: {}분, 중단: {}",
                    elapsedMinutes, result.abort());
        }
        return result;
    }
}
