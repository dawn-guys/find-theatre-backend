package com.dawnguys.findtheatre.external.kopis;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dawnguys.findtheatre.external.kopis.KopisSyncResult.SliceCounts;
import com.dawnguys.findtheatre.external.kopis.KopisSyncResult.Status;
import com.dawnguys.findtheatre.support.MutableClock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class KopisSyncSchedulerTest {

    @Mock
    private KopisPerformanceSyncService kopisPerformanceSyncService;

    @InjectMocks
    private KopisSyncScheduler scheduler;

    @Test
    void 오늘_기준_범위와_변경분_기준일과_110분_한도로_일일_동기화를_실행한다() {
        // given
        LocalDate today = LocalDate.of(2026, 9, 26);
        MutableClock clock = new MutableClock(Instant.parse("2026-09-25T19:00:00Z"), ZoneOffset.UTC);
        when(kopisPerformanceSyncService.sync(any())).thenReturn(
                new KopisSyncResult(Status.SUCCESS, 0, 0, 0, 0, new SliceCounts(0, 0, 0, 0), List.of(), null, null));

        // when
        scheduler.syncDaily(today, clock);

        // then
        ArgumentCaptor<KopisSyncRequest> captor = ArgumentCaptor.forClass(KopisSyncRequest.class);
        verify(kopisPerformanceSyncService).sync(captor.capture());
        KopisSyncRequest request = captor.getValue();
        assertThat(request.mode()).isEqualTo(KopisSyncRequest.Mode.DAILY);
        assertThat(request.startDate()).isEqualTo(LocalDate.of(2026, 8, 27));  // 오늘-30
        assertThat(request.endDate()).isEqualTo(LocalDate.of(2026, 12, 24));   // 오늘+89 (총 120일)
        assertThat(request.changedSince()).isEqualTo(LocalDate.of(2026, 9, 19)); // 오늘-7
        assertThat(request.today()).isEqualTo(today);

        // 한도는 시작부터 110분
        clock.advance(Duration.ofMinutes(110).minusSeconds(1));
        assertThatCode(() -> request.deadline().checkBeforeCall()).doesNotThrowAnyException();
        clock.advance(Duration.ofSeconds(1));
        assertThatThrownBy(() -> request.deadline().checkBeforeCall()).isInstanceOf(KopisSyncAbortedException.class);
    }
}
