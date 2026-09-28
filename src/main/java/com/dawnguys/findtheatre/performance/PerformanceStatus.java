package com.dawnguys.findtheatre.performance;

import java.time.LocalDate;
import java.time.ZoneId;

/**
 * 공연 진행 상태. DB에 저장하지 않고 오늘 날짜(Asia/Seoul)와 공연 기간을 비교해 계산한다.
 * performances.state 컬럼(KOPIS 원문 값)은 적재 시점 값이라 시간이 지나면 실제 상태와 어긋난다.
 */
public enum PerformanceStatus {
    UPCOMING,
    ONGOING,
    ENDED;

    public static final ZoneId ZONE = ZoneId.of("Asia/Seoul");

    public static LocalDate today() {
        return LocalDate.now(ZONE);
    }

    public static PerformanceStatus of(LocalDate startDate, LocalDate endDate, boolean openRun, LocalDate today) {
        if (today.isBefore(startDate)) {
            return UPCOMING;
        }
        if (!openRun && today.isAfter(endDate)) {
            return ENDED;
        }
        return ONGOING;
    }
}
