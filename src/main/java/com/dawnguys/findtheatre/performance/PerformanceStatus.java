package com.dawnguys.findtheatre.performance;

import java.time.Clock;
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

    /** 테스트에서 날짜를 통제할 수 있도록 시계를 받는 형태. 시계의 존과 무관하게 KST 기준 날짜를 돌려준다. */
    public static LocalDate today(Clock clock) {
        return LocalDate.now(clock.withZone(ZONE));
    }

    /**
     * 종료 여부는 종료일과 오늘(KST) 비교로 판단한다. 오픈런이거나 종료일이 없으면 종료로 보지 않는다.
     * 시작일이 없는 데이터는 상태를 알 수 없어 공연 중으로 취급한다(찜 목록에서 사라지지 않게).
     */
    public static PerformanceStatus of(LocalDate startDate, LocalDate endDate, boolean openRun, LocalDate today) {
        if (startDate != null && today.isBefore(startDate)) {
            return UPCOMING;
        }
        if (isEnded(endDate, openRun, today)) {
            return ENDED;
        }
        return ONGOING;
    }

    /** 찜 목록 정렬의 그룹 판정과 같은 규칙. WishlistRepository의 JPQL ORDER BY와 짝을 맞춰 유지한다. */
    public static boolean isEnded(LocalDate endDate, boolean openRun, LocalDate today) {
        return !openRun && endDate != null && today.isAfter(endDate);
    }
}
