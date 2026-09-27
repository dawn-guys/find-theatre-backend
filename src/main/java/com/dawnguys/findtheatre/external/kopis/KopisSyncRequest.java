package com.dawnguys.findtheatre.external.kopis;

import java.time.LocalDate;

/**
 * 공연 동기화 한 번의 실행 조건.
 *
 * @param mode         INSERT_ONLY: DB에 없는 공연만 insert(기존 공연은 어떤 경우에도 수정하지 않음).
 *                     DAILY: 변경분 갱신 + 전체 목록 처리(누락분 insert, 오늘 조각 재검증).
 * @param startDate    조회 범위 시작(공연 기간 기준)
 * @param endDate      조회 범위 끝
 * @param changedSince DAILY 전용. KOPIS가 이 날짜 이후 등록·수정됐다고 알려준 공연을 갱신한다(afterdate).
 * @param today        DAILY 전용. 요일별 조각 계산 기준일.
 * @param deadline     실행 시간 한도
 */
public record KopisSyncRequest(
        Mode mode,
        LocalDate startDate,
        LocalDate endDate,
        LocalDate changedSince,
        LocalDate today,
        KopisSyncDeadline deadline) {

    public enum Mode { INSERT_ONLY, DAILY }

    public static KopisSyncRequest insertOnly(LocalDate startDate, LocalDate endDate) {
        return new KopisSyncRequest(Mode.INSERT_ONLY, startDate, endDate, null, null, KopisSyncDeadline.none());
    }

    public static KopisSyncRequest daily(LocalDate startDate, LocalDate endDate, LocalDate changedSince,
            LocalDate today, KopisSyncDeadline deadline) {
        return new KopisSyncRequest(Mode.DAILY, startDate, endDate, changedSince, today, deadline);
    }

    public boolean isDaily() {
        return mode == Mode.DAILY;
    }
}
