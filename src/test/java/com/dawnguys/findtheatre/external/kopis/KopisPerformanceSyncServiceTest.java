package com.dawnguys.findtheatre.external.kopis;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dawnguys.findtheatre.external.kopis.dto.KopisPerformanceItem;
import com.dawnguys.findtheatre.performance.PerformanceRepository;
import com.dawnguys.findtheatre.theatre.TheatreRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.stubbing.Answer;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class KopisPerformanceSyncServiceTest {

    // 31일 이내라 구간 하나만 조회한다.
    private static final LocalDate START = LocalDate.of(2026, 9, 15);
    private static final LocalDate END = LocalDate.of(2026, 9, 20);

    @Mock
    private KopisClient kopisClient;

    @Mock
    private KopisApiThrottle kopisApiThrottle;

    @Mock
    private KopisTheatreSyncService kopisTheatreSyncService;

    @Mock
    private PerformanceRepository performanceRepository;

    @Mock
    private TheatreRepository theatreRepository;

    @InjectMocks
    private KopisPerformanceSyncService syncService;

    @Test
    void 중단_예외가_나면_다음_공연으로_넘어가지_않고_실행을_멈춘다() {
        // given: 목록 조회는 통과, 첫 공연의 상세 조회에서 중단 신호
        when(kopisClient.fetchPerformances(any(), any(), anyInt(), anyInt(), isNull()))
                .thenReturn(List.of(item("PF1"), item("PF2")));
        when(kopisApiThrottle.call(any()))
                .thenAnswer(passThrough())
                .thenThrow(new KopisSyncAbortedException("인터럽트", new InterruptedException()));

        // when & then: 예외가 밖으로 새지 않고 정리돼 끝난다
        assertThatCode(() -> syncService.importPerformances(START, END)).doesNotThrowAnyException();

        // 목록 1번 + 첫 공연 상세 1번에서 멈춘다. 두 번째 공연과 다음 페이지는 시도하지 않는다.
        verify(kopisApiThrottle, times(2)).call(any());
        verify(performanceRepository, never()).existsByKopisId("PF2");
    }

    @Test
    void 공연_1건의_데이터_오류는_그_건만_건너뛰고_다음_공연을_계속_처리한다() {
        // given: 첫 페이지에 공연 2건, 두 번째 페이지는 비어 있음
        when(kopisClient.fetchPerformances(any(), any(), anyInt(), anyInt(), isNull()))
                .thenReturn(List.of(item("PF1"), item("PF2")))
                .thenReturn(List.of());
        when(kopisApiThrottle.call(any()))
                .thenAnswer(passThrough())
                .thenThrow(new IllegalArgumentException("예상 밖 날짜 형식"))
                .thenAnswer(passThrough());

        // when
        syncService.importPerformances(START, END);

        // then: PF1은 오류로 건너뛰고, PF2는 상세 조회까지 진행한다
        verify(kopisClient).fetchPerformanceDetail("PF2");
        verify(kopisClient, never()).fetchPerformanceDetail("PF1");
        verify(performanceRepository, times(2)).existsByKopisId(anyString());
    }

    private static Answer<Object> passThrough() {
        return invocation -> invocation.<Supplier<?>>getArgument(0).get();
    }

    private static KopisPerformanceItem item(String mt20id) {
        KopisPerformanceItem item = new KopisPerformanceItem();
        ReflectionTestUtils.setField(item, "mt20id", mt20id);
        return item;
    }
}
