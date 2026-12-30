package com.dawnguys.findtheatre.theatre;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.dawnguys.findtheatre.external.map.GeocodingClient;
import com.dawnguys.findtheatre.external.map.NaverLocalSearchClient;
import com.dawnguys.findtheatre.performance.PerformanceRepository;
import com.dawnguys.findtheatre.performance.dto.TheatrePerformanceCount;
import com.dawnguys.findtheatre.theatre.dto.TheatreMapResponse;
import com.dawnguys.findtheatre.wishlist.WishlistRepository;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * 지도 범위 조회가 극장별 공연 수를 응답에 어떻게 채우는지 확인한다.
 * 공연 수 쿼리 자체는 PerformanceRepositoryTest가 확인하고, 여기서는 쿼리 결과를 응답으로 옮기는 서비스의 처리를 본다.
 * DB 없이 도는 단위 테스트다.
 */
@ExtendWith(MockitoExtension.class)
class TheatreServiceTest {

    @Mock
    private TheatreRepository theatreRepository;

    @Mock
    private PerformanceRepository performanceRepository;

    @Mock
    private GeocodingClient geocodingClient;

    @Mock
    private WishlistRepository wishlistRepository;

    @Mock
    private NaverLocalSearchClient naverLocalSearchClient;

    @InjectMocks
    private TheatreService theatreService;

    @Test
    void 범위_안에_극장이_없으면_공연_수를_세지_않고_빈_목록을_돌려준다() {
        // given
        stubTheatresInBounds(List.of());

        // when
        List<TheatreMapResponse> result = getForMap();

        // then
        assertThat(result).isEmpty();
        verifyNoInteractions(performanceRepository);
    }

    @Test
    void 공연이_없는_극장은_공연_수를_0으로_채우고_첫_극장만_가장_가까운_극장으로_표시한다() {
        // given: 가까운 순으로 극장 2곳이 오고, 공연 수 쿼리 결과에는 첫 극장만 있다
        stubTheatresInBounds(List.of(theatre(1L, "가까운극장"), theatre(2L, "먼극장")));
        when(performanceRepository.countNotEndedByTheatreIds(eq(List.of(1L, 2L)), any(LocalDate.class)))
                .thenReturn(List.of(new TheatrePerformanceCount(1L, 3L)));

        // when
        List<TheatreMapResponse> result = getForMap();

        // then
        assertThat(result).hasSize(2);
        assertThat(result.get(0).getId()).isEqualTo(1L);
        assertThat(result.get(0).getPerformanceCount()).isEqualTo(3);
        assertThat(result.get(0).isNearest()).isTrue();
        assertThat(result.get(1).getId()).isEqualTo(2L);
        assertThat(result.get(1).getPerformanceCount()).isZero();
        assertThat(result.get(1).isNearest()).isFalse();
    }

    private List<TheatreMapResponse> getForMap() {
        return theatreService.getForMapInBounds(37.0, 126.0, 38.0, 127.0, 37.5, 126.5);
    }

    private void stubTheatresInBounds(List<Theatre> theatres) {
        when(theatreRepository.findByBoundsOrderByDistance(
                anyDouble(), anyDouble(), anyDouble(), anyDouble(), anyDouble(), anyDouble()))
                .thenReturn(theatres);
    }

    private Theatre theatre(Long id, String name) {
        Theatre theatre = Theatre.builder().kopisId("FC-" + id).name(name).build();
        ReflectionTestUtils.setField(theatre, "id", id);
        return theatre;
    }
}
