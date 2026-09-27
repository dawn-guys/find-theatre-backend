package com.dawnguys.findtheatre.external.kopis;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * 동기화 실행 시간 한도. "새 작업을 시작하지 않는 한도"라서 진행 중인 호출을 끊지는 않는다.
 * KopisApiThrottle이 매 KOPIS 호출과 재시도 대기 전에 확인하고, 넘었으면 중단 예외를 던진다.
 */
public final class KopisSyncDeadline {

    private static final KopisSyncDeadline NONE = new KopisSyncDeadline(null, null, null);

    private final Clock clock;
    private final Instant deadline;
    private final Duration limit;

    private KopisSyncDeadline(Clock clock, Instant deadline, Duration limit) {
        this.clock = clock;
        this.deadline = deadline;
        this.limit = limit;
    }

    /** 한도 없음(로컬 적재처럼 끝날 때까지 실행). */
    public static KopisSyncDeadline none() {
        return NONE;
    }

    public static KopisSyncDeadline after(Clock clock, Duration limit) {
        return new KopisSyncDeadline(clock, clock.instant().plus(limit), limit);
    }

    /** 한도가 지났으면 새 KOPIS 호출을 시작하지 않고 중단한다. */
    public void checkBeforeCall() {
        if (deadline != null && !clock.instant().isBefore(deadline)) {
            throw new KopisSyncAbortedException(
                    String.format("실행 시간 한도(%d분)가 지나 새 KOPIS 호출을 시작하지 않습니다.", limit.toMinutes()), null);
        }
    }

    /** 기다리는 도중 한도를 넘기게 되면 기다리지 않고 바로 중단한다. cause는 재시도하려던 호출의 실패 원인이다. */
    public void checkBeforeWait(long waitMillis, Throwable cause) {
        if (deadline != null && clock.instant().plusMillis(waitMillis).isAfter(deadline)) {
            throw new KopisSyncAbortedException(
                    String.format("재시도 대기(%d초)가 실행 시간 한도(%d분)를 넘겨 기다리지 않고 중단합니다.",
                            waitMillis / 1000, limit.toMinutes()), cause);
        }
    }
}
