package com.dawnguys.findtheatre.external.kopis;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dawnguys.findtheatre.external.kopis.KopisSyncResult.Abort;
import com.dawnguys.findtheatre.external.kopis.KopisSyncResult.ListedCounts;
import com.dawnguys.findtheatre.external.kopis.KopisSyncResult.Phase;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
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
        when(kopisPerformanceSyncService.sync(any())).thenReturn(result(Status.SUCCESS));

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

    @ParameterizedTest
    @CsvSource({"SUCCESS, INFO", "PARTIAL, WARN", "ABORTED, ERROR"})
    void 결과_상태에_따라_로그_레벨을_나눈다(Status status, String level, CapturedOutput output) {
        // given
        when(kopisPerformanceSyncService.sync(any())).thenReturn(result(status));

        // when
        scheduler.syncDaily(LocalDate.of(2026, 9, 26), new MutableClock(Instant.parse("2026-09-25T19:00:00Z"), ZoneOffset.UTC));

        // then
        assertThat(output.getOut().lines().filter(line -> line.contains("KOPIS 일일 동기화")))
                .singleElement()
                .satisfies(line -> assertThat(line).contains(level).contains("상태: " + status));
    }

    private static KopisSyncResult result(Status status) {
        Abort abort = status == Status.ABORTED ? new Abort(Phase.FULL_LIST, null, null, null, "테스트 중단") : null;
        return new KopisSyncResult(status, 0, 0, 0, status == Status.PARTIAL ? 1 : 0, new ListedCounts(0, 0, 0, 0, true),
                new SliceCounts(0, 0, 0, 0), List.of(), null, abort);
    }
}
