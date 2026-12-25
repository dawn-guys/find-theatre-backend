package com.dawnguys.findtheatre.external.kopis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dawnguys.findtheatre.external.kopis.dto.KopisFacilityDetailItem;
import com.dawnguys.findtheatre.external.kopis.dto.KopisFacilityItem;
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
    void 공연시설_검색_결과가_없으면_주소로_시도와_구군을_채운다() {
        // given
        KopisFacilityDetailItem detail = facilityDetail("FC1", "시설상세의 극장명", "서울특별시 종로구");
        when(kopisClient.fetchFacilityDetail("FC1")).thenReturn(detail);
        when(kopisClient.searchFacilitiesByName("시설상세의 극장명")).thenReturn(List.of());

        // when
        Theatre theatre = theatreSyncService.createTheatre("FC1", "공연에 적힌 극장", KopisSyncDeadline.none());

        // then
        assertThat(theatre.getName()).isEqualTo("시설상세의 극장명");
        assertThat(theatre.getAddress()).isEqualTo("서울특별시 종로구");
        assertThat(theatre.getSido()).isEqualTo("서울");
        assertThat(theatre.getGugun()).isEqualTo("종로구");
    }

    @Test
    void 공연시설_검색_결과가_여러건이면_주소로_시도와_구군을_채운다() {
        // given
        KopisFacilityDetailItem detail = facilityDetail("FC1", "아트하우스", "경상남도 창원시 성산구 용지로169번길 11-13");
        when(kopisClient.fetchFacilityDetail("FC1")).thenReturn(detail);
        when(kopisClient.searchFacilitiesByName("아트하우스"))
                .thenReturn(List.of(facilityItem("서울", "종로구"), facilityItem("부산", "해운대구")));

        // when
        Theatre theatre = theatreSyncService.createTheatre("FC1", "공연에 적힌 극장", KopisSyncDeadline.none());

        // then
        assertThat(theatre.getSido()).isEqualTo("경남");
        assertThat(theatre.getGugun()).isEqualTo("창원시");
    }

    @Test
    void 공연시설_검색_결과가_정확히_한건이면_KOPIS_목록의_값을_그대로_쓴다() {
        // given
        KopisFacilityDetailItem detail = facilityDetail("FC1", "시설상세의 극장명", "서울특별시 종로구");
        when(kopisClient.fetchFacilityDetail("FC1")).thenReturn(detail);
        when(kopisClient.searchFacilitiesByName("시설상세의 극장명"))
                .thenReturn(List.of(facilityItem("전남광주", "북구")));

        // when
        Theatre theatre = theatreSyncService.createTheatre("FC1", "공연에 적힌 극장", KopisSyncDeadline.none());

        // then
        assertThat(theatre.getSido()).isEqualTo("전남광주");
        assertThat(theatre.getGugun()).isEqualTo("북구");
    }

    @Test
    void 검색_결과가_없고_주소로도_알_수_없으면_시도와_구군을_비운다() {
        // given
        KopisFacilityDetailItem detail = facilityDetail("FC1", "시설상세의 극장명", "알 수 없는 주소 1");
        when(kopisClient.fetchFacilityDetail("FC1")).thenReturn(detail);
        when(kopisClient.searchFacilitiesByName("시설상세의 극장명")).thenReturn(List.of());

        // when
        Theatre theatre = theatreSyncService.createTheatre("FC1", "공연에 적힌 극장", KopisSyncDeadline.none());

        // then
        assertThat(theatre.getSido()).isNull();
        assertThat(theatre.getGugun()).isNull();
    }

    private static KopisFacilityDetailItem facilityDetail(String mt10id, String name, String address) {
        KopisFacilityDetailItem detail = new KopisFacilityDetailItem();
        ReflectionTestUtils.setField(detail, "mt10id", mt10id);
        ReflectionTestUtils.setField(detail, "facilityName", name);
        ReflectionTestUtils.setField(detail, "address", address);
        return detail;
    }

    private static KopisFacilityItem facilityItem(String sido, String gugun) {
        KopisFacilityItem item = new KopisFacilityItem();
        ReflectionTestUtils.setField(item, "sido", sido);
        ReflectionTestUtils.setField(item, "gugun", gugun);
        return item;
    }
}
