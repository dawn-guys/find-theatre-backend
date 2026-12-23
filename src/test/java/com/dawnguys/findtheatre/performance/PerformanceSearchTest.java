package com.dawnguys.findtheatre.performance;

import static org.assertj.core.api.Assertions.assertThat;

import com.dawnguys.findtheatre.performance.dto.PerformanceListResponse;
import com.dawnguys.findtheatre.performance.dto.PerformanceSearchCondition;
import com.dawnguys.findtheatre.theatre.Theatre;
import com.dawnguys.findtheatre.theatre.TheatreRepository;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.test.context.ActiveProfiles;

/**
 * 공연 검색이 id를 먼저 찾고 그 공연만 읽는지, 그러면서 결과와 순서가 그대로인지 검증한다.
 * 만든 데이터는 테스트가 직접 지운다.
 */
@SpringBootTest(properties = {
        "logging.level.org.hibernate.SQL=debug",
        "spring.jpa.properties.hibernate.format_sql=false"
})
@ActiveProfiles({ "local", "test" })
@ExtendWith(OutputCaptureExtension.class)
class PerformanceSearchTest {

    private static final LocalDate TODAY = PerformanceStatus.today();

    @Autowired
    private PerformanceService performanceService;

    @Autowired
    private PerformanceRepository performanceRepository;

    @Autowired
    private TheatreRepository theatreRepository;

    private Theatre seoul;
    private Theatre busan;
    private final List<Performance> saved = new ArrayList<>();

    @BeforeEach
    void setUp() {
        seoul = theatreRepository.save(
                Theatre.builder().kopisId("FC-SEARCH-1").name("서울극장").sido("서울").gugun("종로구").build());
        busan = theatreRepository.save(
                Theatre.builder().kopisId("FC-SEARCH-2").name("부산극장").sido("부산").gugun("중구").build());
        // 저장 순서(id)와 시작일 순서를 다르게 둔다.
        save("검색 시험 다", "연극", seoul, TODAY.plusDays(3), TODAY.plusDays(9));
        save("검색 시험 가", "연극", busan, TODAY.minusDays(3), TODAY.plusDays(9));
        save("검색시험 나", "뮤지컬", seoul, TODAY.plusDays(1), null);
        save("검색 시험 라", "연극", seoul, TODAY.plusDays(3), TODAY.plusDays(5));
        save("검색 시험 종료", "연극", seoul, TODAY.minusDays(9), TODAY.minusDays(1));
        save("다른 공연", "연극", seoul, TODAY, TODAY.plusDays(1));
    }

    @AfterEach
    void tearDown() {
        performanceRepository.deleteAll(saved);
        theatreRepository.deleteAll(List.of(seoul, busan));
    }

    @Test
    void 키워드로_찾은_공연을_시작일과_id_순서로_공연장과_함께_돌려준다() {
        Page<PerformanceListResponse> page = performanceService.searchPerformances(keyword("검색 시험"),
                PageRequest.of(0, 10));

        assertThat(page.getContent()).extracting(PerformanceListResponse::name)
                .containsExactly("검색 시험 가", "검색시험 나", "검색 시험 다", "검색 시험 라");
        assertThat(page.getContent()).extracting(response -> response.theatre().name())
                .containsExactly("부산극장", "서울극장", "서울극장", "서울극장");
    }

    @Test
    void 페이지를_나눠도_빠지거나_겹치지_않고_전체_개수가_맞다() {
        Page<PerformanceListResponse> first = performanceService.searchPerformances(keyword("검색시험"),
                PageRequest.of(0, 3));
        Page<PerformanceListResponse> second = performanceService.searchPerformances(keyword("검색시험"),
                PageRequest.of(1, 3));

        assertThat(first.getTotalElements()).isEqualTo(4);
        assertThat(first.getContent()).extracting(PerformanceListResponse::name)
                .containsExactly("검색 시험 가", "검색시험 나", "검색 시험 다");
        assertThat(second.getContent()).extracting(PerformanceListResponse::name).containsExactly("검색 시험 라");
    }

    @Test
    void 지역과_장르_조건을_함께_적용한다() {
        PerformanceSearchCondition condition = new PerformanceSearchCondition("검색시험", List.of("연극"),
                List.of("서울"), List.of("종로구"), null, null, null);

        assertThat(performanceService.searchPerformances(condition, PageRequest.of(0, 10)).getContent())
                .extracting(PerformanceListResponse::name).containsExactly("검색 시험 다", "검색 시험 라");
    }

    @Test
    void 정렬을_지정하면_그_순서로_돌려준다() {
        Page<PerformanceListResponse> page = performanceService.searchPerformances(keyword("검색 시험"),
                PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "name")));

        List<String> names = page.getContent().stream().map(PerformanceListResponse::name).toList();
        assertThat(names).hasSize(4).isEqualTo(performanceRepository
                .findAll(PerformanceSpecification.from(keyword("검색 시험")), Sort.by(Sort.Direction.DESC, "name"))
                .stream().map(Performance::getName).toList());
    }

    @Test
    void 결과가_없으면_빈_페이지를_돌려준다() {
        Page<PerformanceListResponse> page = performanceService.searchPerformances(keyword("없는공연이름"),
                PageRequest.of(0, 10));

        assertThat(page.getContent()).isEmpty();
        assertThat(page.getTotalElements()).isZero();
    }

    @Test
    void 이름으로_거르는_쿼리는_줄거리_같은_긴_컬럼을_읽지_않는다(CapturedOutput output) {
        int before = output.getOut().length();

        performanceService.searchPerformances(keyword("검색 시험"), PageRequest.of(0, 2));

        List<String> filterQueries = output.getOut().substring(before).lines()
                .filter(line -> line.contains("replace(")).toList();
        assertThat(filterQueries).hasSize(2).noneMatch(line -> line.contains("synopsis"));
    }

    private static PerformanceSearchCondition keyword(String keyword) {
        return new PerformanceSearchCondition(keyword, null, null, null, null, null, null);
    }

    private void save(String name, String genre, Theatre theatre, LocalDate startDate, LocalDate endDate) {
        saved.add(performanceRepository.save(Performance.builder().kopisId("PF-SEARCH-" + saved.size()).name(name)
                .genre(genre).theatre(theatre).startDate(startDate).endDate(endDate).build()));
    }
}
