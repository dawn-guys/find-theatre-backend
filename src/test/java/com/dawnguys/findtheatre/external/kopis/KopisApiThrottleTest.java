package com.dawnguys.findtheatre.external.kopis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClientException;

class KopisApiThrottleTest {

    private final KopisApiThrottle throttle = new KopisApiThrottle();

    @AfterEach
    void clearInterrupt() {
        // 다른 테스트에 인터럽트 플래그가 새지 않게 지운다.
        Thread.interrupted();
    }

    @Test
    void 호출_간격_대기_중_인터럽트되면_중단_예외가_나고_인터럽트_플래그가_유지된다() {
        // given: 인터럽트 상태면 Thread.sleep이 바로 InterruptedException을 던진다.
        Thread.currentThread().interrupt();

        // when & then
        assertThatThrownBy(() -> throttle.call(() -> "ok"))
                .isInstanceOf(KopisSyncAbortedException.class)
                .hasCauseInstanceOf(InterruptedException.class);
        assertThat(Thread.currentThread().isInterrupted()).isTrue();
    }

    @Test
    void 재시도_백오프_대기_중_인터럽트되면_재시도하지_않고_중단_예외가_난다() {
        // given
        int[] attempts = {0};
        Thread.currentThread().interrupt();

        // when & then
        assertThatThrownBy(() -> throttle.call(() -> {
            attempts[0]++;
            throw new RestClientException("Request Blocked");
        }))
                .isInstanceOf(KopisSyncAbortedException.class)
                .hasCauseInstanceOf(InterruptedException.class);
        assertThat(attempts[0]).isEqualTo(1);
        assertThat(Thread.currentThread().isInterrupted()).isTrue();
    }
}
