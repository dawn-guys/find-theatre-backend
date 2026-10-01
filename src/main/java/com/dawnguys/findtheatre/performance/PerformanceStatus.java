package com.dawnguys.findtheatre.performance;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;

public enum PerformanceStatus {
    UPCOMING, ONGOING, ENDED;

    public static final ZoneId ZONE = ZoneId.of("Asia/Seoul");

    public static LocalDate today() {
        return LocalDate.now(ZONE);
    }

    public static LocalDate today(Clock clock) {
        return LocalDate.now(clock.withZone(ZONE));
    }

    public static PerformanceStatus of(LocalDate startDate, LocalDate endDate, boolean openRun, LocalDate today) {
        if (startDate != null && today.isBefore(startDate)) {
            return UPCOMING;
        }
        if (isEnded(endDate, openRun, today)) {
            return ENDED;
        }
        return ONGOING;
    }

    /**
     * openRun(오픈런) 공연은 endDate가 과거로 찍혀 있어도 종료로 보지 않는다.
     * KOPIS 데이터 특성상 오픈런 공연은 최초 등록 시점의 예정 종료일이 그대로 남아있는 경우가 많아,
     * endDate만 보면 실제로는 계속 공연 중인데도 종료로 잘못 판단하게 된다(2026-10-01 확인).
     *
     * ⚠️ 이 판단 기준은 PerformanceRepository.findAllExcludingEnded 및
     * PerformanceSpecification의 종료 판단과 반드시 같은 기준을 유지해야 한다.
     */
    public static boolean isEnded(LocalDate endDate, boolean openRun, LocalDate today) {
        return !openRun && endDate != null && today.isAfter(endDate);
    }
}