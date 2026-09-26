package com.dawnguys.findtheatre.performance;

import static org.assertj.core.api.Assertions.assertThat;

import com.dawnguys.findtheatre.theatre.Theatre;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class PerformanceTest {

    private static final LocalDateTime CREATED_AT = LocalDateTime.of(2026, 9, 1, 10, 0);
    private static final LocalDateTime UPDATED_AT = LocalDateTime.of(2026, 9, 2, 10, 0);

    @Test
    void updateFrom은_KOPIS_필드와_극장과_컬렉션을_새_값으로_바꾼다() {
        // given
        Theatre oldTheatre = Theatre.builder().kopisId("FC1").name("이전 극장").build();
        Theatre newTheatre = Theatre.builder().kopisId("FC2").name("새 극장").build();
        Performance performance = performance("PF1", "이전 이름", oldTheatre,
                LocalDateTime.of(2026, 8, 1, 9, 0), LocalDateTime.of(2026, 8, 2, 9, 0),
                List.of("old-1.jpg", "old-2.jpg"), List.of(site("이전 예매처")));
        List<String> managedImages = performance.getIntroImageUrls();
        List<TicketingSite> managedSites = performance.getTicketingSites();

        Performance source = performance("PF1", "새 이름", newTheatre,
                LocalDateTime.of(2026, 8, 3, 9, 0), LocalDateTime.of(2026, 9, 20, 18, 30),
                List.of("new-1.jpg"), List.of(site("예매처 A"), site("예매처 B")));

        // when
        performance.updateFrom(source);

        // then
        assertThat(performance)
                .usingRecursiveComparison()
                .ignoringFields("id", "kopisId", "createdAt", "updatedAt")
                .isEqualTo(source);
        assertThat(performance.getTheatre()).isSameAs(newTheatre);
        assertThat(performance.getKopisRegisteredAt()).isEqualTo(LocalDateTime.of(2026, 8, 3, 9, 0));
        assertThat(performance.getKopisUpdatedAt()).isEqualTo(LocalDateTime.of(2026, 9, 20, 18, 30));
        assertThat(performance.getIntroImageUrls()).containsExactly("new-1.jpg");
        assertThat(performance.getTicketingSites()).extracting(TicketingSite::getName)
                .containsExactly("예매처 A", "예매처 B");
        // Hibernate가 관리하는 컬렉션 인스턴스는 그대로 두고 내용만 바꾼다.
        assertThat(performance.getIntroImageUrls()).isSameAs(managedImages);
        assertThat(performance.getTicketingSites()).isSameAs(managedSites);
    }

    @Test
    void updateFrom은_id와_kopisId와_로컬_감사_시각을_바꾸지_않는다() {
        // given
        Performance performance = performance("PF1", "이전 이름", null, null, null, List.of(), List.of());
        ReflectionTestUtils.setField(performance, "id", 10L);
        ReflectionTestUtils.setField(performance, "createdAt", CREATED_AT);
        ReflectionTestUtils.setField(performance, "updatedAt", UPDATED_AT);

        Performance source = performance("PF-OTHER", "새 이름", null, null, null, List.of(), List.of());
        ReflectionTestUtils.setField(source, "id", 99L);
        ReflectionTestUtils.setField(source, "createdAt", LocalDateTime.of(2026, 9, 26, 4, 0));
        ReflectionTestUtils.setField(source, "updatedAt", LocalDateTime.of(2026, 9, 26, 4, 0));

        // when
        performance.updateFrom(source);

        // then
        assertThat(performance.getName()).isEqualTo("새 이름");
        assertThat(performance.getId()).isEqualTo(10L);
        assertThat(performance.getKopisId()).isEqualTo("PF1");
        assertThat(performance.getCreatedAt()).isEqualTo(CREATED_AT);
        assertThat(performance.getUpdatedAt()).isEqualTo(UPDATED_AT);
    }

    @Test
    void updateFrom은_컬렉션_내용이_같으면_교체하지_않는다() {
        // given
        Performance performance = performance("PF1", "이전 이름", null, null, null,
                List.of("a.jpg", "b.jpg"), List.of(site("예매처 A"), site("예매처 B")));
        ClearCountingList<String> images = trackImages(performance);
        ClearCountingList<TicketingSite> sites = trackSites(performance);
        Performance source = performance("PF1", "새 이름", null, null, null,
                List.of("a.jpg", "b.jpg"), List.of(site("예매처 A"), site("예매처 B")));

        // when
        performance.updateFrom(source);

        // then
        assertThat(performance.getName()).isEqualTo("새 이름");
        assertThat(images.clears).isZero();
        assertThat(sites.clears).isZero();
    }

    @Test
    void updateFrom은_예매처_순서만_다르면_교체하지_않는다() {
        // given: 예매처는 순서 컬럼이 없어 DB에서 읽는 순서가 보장되지 않는다.
        Performance performance = performance("PF1", "이전 이름", null, null, null,
                List.of(), List.of(site("예매처 A"), site("예매처 B")));
        ClearCountingList<TicketingSite> sites = trackSites(performance);
        Performance source = performance("PF1", "새 이름", null, null, null,
                List.of(), List.of(site("예매처 B"), site("예매처 A")));

        // when
        performance.updateFrom(source);

        // then
        assertThat(sites.clears).isZero();
    }

    @Test
    void updateFrom은_예매처_개수가_다르면_교체한다() {
        // given: 같은 예매처가 두 번 있던 것이 한 번으로 바뀜
        Performance performance = performance("PF1", "이전 이름", null, null, null,
                List.of(), List.of(site("예매처 A"), site("예매처 A")));
        ClearCountingList<TicketingSite> sites = trackSites(performance);
        Performance source = performance("PF1", "새 이름", null, null, null, List.of(), List.of(site("예매처 A")));

        // when
        performance.updateFrom(source);

        // then
        assertThat(sites.clears).isEqualTo(1);
        assertThat(performance.getTicketingSites()).containsExactly(site("예매처 A"));
    }

    @Test
    void updateFrom은_소개_이미지_순서가_바뀌면_교체한다() {
        // given: 소개 이미지는 순서가 의미 있다(@OrderColumn).
        Performance performance = performance("PF1", "이전 이름", null, null, null, List.of("a.jpg", "b.jpg"), List.of());
        ClearCountingList<String> images = trackImages(performance);
        Performance source = performance("PF1", "새 이름", null, null, null, List.of("b.jpg", "a.jpg"), List.of());

        // when
        performance.updateFrom(source);

        // then
        assertThat(images.clears).isEqualTo(1);
        assertThat(performance.getIntroImageUrls()).containsExactly("b.jpg", "a.jpg");
    }

    /** clear() 호출 횟수를 세어 컬렉션을 교체했는지 확인한다. */
    private static class ClearCountingList<T> extends ArrayList<T> {

        private int clears;

        ClearCountingList(List<T> values) {
            super(values);
        }

        @Override
        public void clear() {
            clears++;
            super.clear();
        }
    }

    private static ClearCountingList<String> trackImages(Performance performance) {
        ClearCountingList<String> images = new ClearCountingList<>(performance.getIntroImageUrls());
        ReflectionTestUtils.setField(performance, "introImageUrls", images);
        return images;
    }

    private static ClearCountingList<TicketingSite> trackSites(Performance performance) {
        ClearCountingList<TicketingSite> sites = new ClearCountingList<>(performance.getTicketingSites());
        ReflectionTestUtils.setField(performance, "ticketingSites", sites);
        return sites;
    }

    private static Performance performance(String kopisId, String name, Theatre theatre,
            LocalDateTime kopisRegisteredAt, LocalDateTime kopisUpdatedAt,
            List<String> introImageUrls, List<TicketingSite> ticketingSites) {
        boolean isNew = name.startsWith("새");
        return Performance.builder()
                .kopisId(kopisId)
                .name(name)
                .ageLimit(isNew ? "만 12세 이상" : "전체 관람가")
                .runtime(isNew ? "2시간" : "1시간 30분")
                .synopsis(isNew ? "새 줄거리" : "이전 줄거리")
                .genre(isNew ? "뮤지컬" : "연극")
                .forChildren(!isNew)
                .startDate(isNew ? LocalDate.of(2026, 10, 1) : LocalDate.of(2026, 9, 1))
                .endDate(isNew ? LocalDate.of(2026, 12, 31) : LocalDate.of(2026, 9, 30))
                .posterUrl(isNew ? "new-poster.jpg" : "old-poster.jpg")
                .area(isNew ? "부산광역시" : "서울특별시")
                .openRun(isNew)
                .state(isNew ? "공연예정" : "공연중")
                .cast(isNew ? "새 출연진" : "이전 출연진")
                .ticketPrice(isNew ? "전석 50,000원" : "전석 30,000원")
                .visit(isNew)
                .daehakro(!isNew)
                .festival(isNew)
                .musical(isNew)
                .kopisRegisteredAt(kopisRegisteredAt)
                .kopisUpdatedAt(kopisUpdatedAt)
                .showTimeGuidance(isNew ? "화요일(19:30)" : "월요일(20:00)")
                .theatre(theatre)
                .introImageUrls(new ArrayList<>(introImageUrls))
                .ticketingSites(new ArrayList<>(ticketingSites))
                .build();
    }

    private static TicketingSite site(String name) {
        return TicketingSite.builder().name(name).url("https://ticket.example/" + name).build();
    }
}
