package com.dawnguys.findtheatre.external.kopis;

import java.util.function.Supplier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;

/**
 * KOPIS 호출 속도 제한과 차단 시 재시도를 담당한다. KOPIS를 호출하는 모든 서비스가 이 빈을 공유해서
 * 실제 초당 호출 수가 서비스 경계와 무관하게 하나로 관리되게 한다.
 */
@Slf4j
@Component
public class KopisApiThrottle {

    // KOPIS는 초당 10회 초과 호출 시 서비스를 중단시킨다. 10회 호출할 때마다 5초씩 크게 쉬되,
    // 그 10회 자체가 1초 안에 몰리지 않도록 호출 사이에도 최소 간격을 둔다.
    private static final int RATE_LIMIT_BATCH_SIZE = 10;
    private static final long RATE_LIMIT_BATCH_DELAY_MILLIS = 5000;
    private static final long MIN_CALL_INTERVAL_MILLIS = 150;
    // 차단(Request Blocked) 감지 시 즉시 포기하지 않고, 1분 -> 2분 -> 4분 -> 8분 -> 16분으로
    // 점점 늘려가며 재시도한다. 5회(총 31분)를 다 실패하면 그때는 정말 안 되는 것으로 보고 중단한다.
    private static final int MAX_RETRIES = 5;
    private static final long RETRY_BACKOFF_BASE_MILLIS = 60_000;

    private int callCount = 0;

    public <T> T call(Supplier<T> apiCall) {
        return call(apiCall, KopisSyncDeadline.none());
    }

    /**
     * 실행 시간 한도를 넘겼으면 호출(재시도 포함)을 시작하지 않고, 재시도 대기가 한도를 넘기게 되면 기다리지 않고
     * KopisSyncAbortedException으로 중단한다.
     */
    public <T> T call(Supplier<T> apiCall, KopisSyncDeadline deadline) {
        try {
            return callWithRetry(apiCall, deadline);
        } finally {
            throttle();
        }
    }

    private <T> T callWithRetry(Supplier<T> apiCall, KopisSyncDeadline deadline) {
        int attempt = 0;
        while (true) {
            deadline.checkBeforeCall();
            try {
                return apiCall.get();
            } catch (RestClientException e) {
                attempt++;
                if (attempt > MAX_RETRIES) {
                    throw e;
                }
                long backoffMillis = RETRY_BACKOFF_BASE_MILLIS * (1L << (attempt - 1));
                deadline.checkBeforeWait(backoffMillis, e);
                log.warn("경고: KOPIS 호출 실패(시도 {}/{}), {}초 후 재시도 - {}",
                        attempt, MAX_RETRIES, backoffMillis / 1000, e.getMessage());
                sleep(backoffMillis);
            }
        }
    }

    private void throttle() {
        sleep(MIN_CALL_INTERVAL_MILLIS);
        callCount++;
        if (callCount % RATE_LIMIT_BATCH_SIZE == 0) {
            sleep(RATE_LIMIT_BATCH_DELAY_MILLIS);
        }
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new KopisSyncAbortedException("KOPIS 호출 대기 중 인터럽트가 발생했습니다.", e);
        }
    }
}
