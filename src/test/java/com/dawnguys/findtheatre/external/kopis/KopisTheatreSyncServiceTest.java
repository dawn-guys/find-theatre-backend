package com.dawnguys.findtheatre.external.kopis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dawnguys.findtheatre.external.kopis.dto.KopisFacilityDetailItem;
import com.dawnguys.findtheatre.theatre.Theatre;
import com.dawnguys.findtheatre.theatre.TheatreRepository;
import java.util.List;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * KOPIS에 공연시설 정보가 없을 때(데이터 없음 응답 → KopisClient가 null·빈 목록으로 바꿈) 극장을 어떻게 만드는지 확인한다.
 */
@ExtendWith(MockitoExtension.class)
class KopisTheatreSyncServiceTest {

    @Mock
    private KopisClient kopisClient;

    @Mock
    private KopisApiThrottle kopisApiThrottle;

    @Mock
    private TheatreRepository theatreRepository;

    @InjectMocks
    private KopisTheatreSyncService theatreSyncService;

    @BeforeEach
    void setUp() {
        when(kopisApiThrottle.call(any(), any()))
                .thenAnswer(invocation -> invocation.<Supplier<?>>getArgument(0).get());
        when(theatreRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void 공연시설상세가_없으면_공연에_있던_시설명만으로_극장을_저장한다() {
        // given
        when(kopisClient.fetchFacilityDetail("FC1")).thenReturn(null);

        // when
        Theatre theatre = theatreSyncService.createTheatre("FC1", "공연에 적힌 극장", KopisSyncDeadline.none());

        // then
        assertThat(theatre.getKopisId()).isEqualTo("FC1");
        assertThat(theatre.getName()).isEqualTo("공연에 적힌 극장");
        assertThat(theatre.getAddress()).isNull();
        verify(kopisClient, never()).searchFacilitiesByName(any());
    }

    @Test
    void 공연시설_검색_결과가_없으면_시도와_구군을_비운다() {
        // given
        KopisFacilityDetailItem detail = new KopisFacilityDetailItem();
        ReflectionTestUtils.setField(detail, "mt10id", "FC1");
        ReflectionTestUtils.setField(detail, "facilityName", "시설상세의 극장명");
        ReflectionTestUtils.setField(detail, "address", "서울특별시 종로구");
        when(kopisClient.fetchFacilityDetail("FC1")).thenReturn(detail);
        when(kopisClient.searchFacilitiesByName("시설상세의 극장명")).thenReturn(List.of());

        // when
        Theatre theatre = theatreSyncService.createTheatre("FC1", "공연에 적힌 극장", KopisSyncDeadline.none());

        // then
        assertThat(theatre.getName()).isEqualTo("시설상세의 극장명");
        assertThat(theatre.getAddress()).isEqualTo("서울특별시 종로구");
        assertThat(theatre.getSido()).isNull();
        assertThat(theatre.getGugun()).isNull();
    }
}
