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
        if (isEnded(endDate, today)) {
            return ENDED;
        }
        return ONGOING;
    }

    /**
     * openRun=true여도 endDate가 지나면 종료로 본다. openRun인데 endDate가 지난 데이터는
     * 원본(KOPIS) 갱신이 안 된 것일 뿐, 실제로는 종료된 공연으로 확인됨(2026-10-02, id=112 등
     * 42건 샘플 확인).
     * 정상적으로 계속되는 오픈런 공연은 endDate 자체가 계속 미래로 갱신되므로,
     * openRun 여부와 무관하게 endDate만으로 판단해도 정확하다.
     *
     * ⚠️ 이 판단 기준은 PerformanceRepository의 findAllExcludingEnded,
     * findOrderByWishlistCountDesc, countNotEndedByTheatreIds 및
     * PerformanceSpecification의 종료 판단과 반드시 같은 기준을 유지해야 한다.
     */
    public static boolean isEnded(LocalDate endDate, LocalDate today) {
        return endDate != null && today.isAfter(endDate);
    }
}
