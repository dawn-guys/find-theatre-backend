package com.dawnguys.findtheatre.external.kopis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dawnguys.findtheatre.support.MutableClock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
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

    @Test
    void KOPIS_오류_응답은_재시도하지_않고_바로_전달한다() {
        // given: 키 오류는 재시도해도 같은 결과다.
        int[] attempts = {0};

        // when & then
        assertThatThrownBy(() -> throttle.call(() -> {
            attempts[0]++;
            throw new KopisApiErrorException("공연목록", "02", "SERVICE KEY IS NOT REGISTERED ERROR");
        }))
                .isInstanceOf(KopisApiErrorException.class);
        assertThat(attempts[0]).isEqualTo(1);
    }

    @Test
    void 실행_시간_한도가_지났으면_호출을_시작하지_않고_중단_예외가_난다() {
        // given
        MutableClock clock = new MutableClock(Instant.parse("2026-09-27T19:00:00Z"), ZoneOffset.UTC);
        KopisSyncDeadline deadline = KopisSyncDeadline.after(clock, Duration.ofMinutes(110));
        clock.advance(Duration.ofMinutes(110));
        int[] attempts = {0};

        // when & then
        assertThatThrownBy(() -> throttle.call(() -> attempts[0]++, deadline))
                .isInstanceOf(KopisSyncAbortedException.class)
                .hasMessageContaining("실행 시간 한도(110분)");
        assertThat(attempts[0]).isZero();
    }

    @Test
    void 재시도_대기가_실행_시간_한도를_넘기면_기다리지_않고_중단_예외가_난다() {
        // given: 한도까지 30초 남았는데 첫 재시도 대기는 60초다.
        MutableClock clock = new MutableClock(Instant.parse("2026-09-27T19:00:00Z"), ZoneOffset.UTC);
        KopisSyncDeadline deadline = KopisSyncDeadline.after(clock, Duration.ofMinutes(110));
        clock.advance(Duration.ofMinutes(110).minusSeconds(30));
        int[] attempts = {0};
        long startedAt = System.nanoTime();

        // when & then
        assertThatThrownBy(() -> throttle.call(() -> {
            attempts[0]++;
            throw new RestClientException("Request Blocked");
        }, deadline))
                .isInstanceOf(KopisSyncAbortedException.class)
                .hasMessageContaining("재시도 대기(60초)")
                .hasCauseInstanceOf(RestClientException.class);
        assertThat(attempts[0]).isEqualTo(1);
        assertThat(Duration.ofNanos(System.nanoTime() - startedAt)).isLessThan(Duration.ofSeconds(10));
    }
}
