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

    /**
     * startDate/endDate는 KOPIS 원본 데이터 특성상 null일 수 있다.
     * startDate가 null이면 이미 시작한 것으로, endDate가 null이면(openRun과 동일하게) 아직 끝나지 않은 것으로
     * 취급한다.
     */
    public static PerformanceStatus of(LocalDate startDate, LocalDate endDate, boolean openRun, LocalDate today) {
        if (startDate != null && today.isBefore(startDate)) {
            return UPCOMING;
        }
        if (!openRun && endDate != null && today.isAfter(endDate)) {
            return ENDED;
        }
        return ONGOING;
    }
}