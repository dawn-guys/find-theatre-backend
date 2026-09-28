package com.dawnguys.findtheatre.common.util;

import com.dawnguys.findtheatre.performance.PerformanceStatus;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;

/**
 * created_at은 timestamp without time zone이라 DB에도, LocalDateTime에도 시간대 정보가 없다.
 * 그대로 내려주면 프론트가 어느 시간대의 벽시계인지 알 수 없으므로, 응답에서는 KST 오프셋을 붙여
 * ISO 8601 형식(2026-09-28T23:10:05+09:00)으로 만든다. 저장은 항상 KST 벽시계다(JpaAuditingConfig).
 */
public final class KstTime {

    private KstTime() {
    }

    public static OffsetDateTime toOffsetDateTime(LocalDateTime kstWallClock) {
        return kstWallClock == null ? null : kstWallClock.atZone(PerformanceStatus.ZONE).toOffsetDateTime();
    }
}
