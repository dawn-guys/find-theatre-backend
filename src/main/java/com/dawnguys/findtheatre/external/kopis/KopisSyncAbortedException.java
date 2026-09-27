package com.dawnguys.findtheatre.external.kopis;

/**
 * KOPIS 동기화 실행 전체를 멈춰야 하는 상황(인터럽트 등)을 알린다.
 * 공연 1건의 데이터 오류와 구분해야 하므로, 동기화 루프의 공연별 예외 처리에서 삼키지 않고 다시 던진다.
 */
public class KopisSyncAbortedException extends RuntimeException {

    public KopisSyncAbortedException(String message, Throwable cause) {
        super(message, cause);
    }
}
