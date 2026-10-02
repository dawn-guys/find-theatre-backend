package com.dawnguys.findtheatre.performance;

import static java.time.DayOfWeek.FRIDAY;
import static java.time.DayOfWeek.MONDAY;
import static java.time.DayOfWeek.SATURDAY;
import static java.time.DayOfWeek.SUNDAY;
import static java.time.DayOfWeek.THURSDAY;
import static java.time.DayOfWeek.TUESDAY;
import static java.time.DayOfWeek.WEDNESDAY;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class ShowDaysTest {

    @Test
    void 단일_요일은_그_요일만_돌려준다() {
        assertThat(ShowDays.parse("목요일(19:30)")).isEqualTo(new ShowDays(List.of(THURSDAY), false));
    }

    @Test
    void 범위와_여러_덩어리를_합쳐_월요일부터_정렬한다() {
        assertThat(ShowDays.parse("토요일 ~ 일요일(14:00,18:30), 화요일(19:30), 수요일 ~ 금요일(19:30)").days())
                .containsExactly(TUESDAY, WEDNESDAY, THURSDAY, FRIDAY, SATURDAY, SUNDAY);
    }

    @Test
    void HOL이_있으면_공휴일에도_공연한다() {
        assertThat(ShowDays.parse("HOL(19:30), 토요일(15:00)")).isEqualTo(new ShowDays(List.of(SATURDAY), true));
    }

    @Test
    void HOL만_있으면_요일은_비어있고_공휴일에만_공연한다() {
        assertThat(ShowDays.parse("HOL(14:00)")).isEqualTo(new ShowDays(List.of(), true));
    }

    @Test
    void 범위_한쪽이_HOL이면_공휴일과_그_요일로_읽는다() {
        assertThat(ShowDays.parse("HOL ~ 토요일(11:00)")).isEqualTo(new ShowDays(List.of(SATURDAY), true));
        // 실제 KOPIS 데이터에 있는 형식
        assertThat(ShowDays.parse("월요일 ~ 금요일(10:00,11:10), 토요일 ~ 일요일(11:00,13:00), HOL ~ 토요일(11:00,13:00)"))
                .isEqualTo(new ShowDays(List.of(MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY, SATURDAY, SUNDAY), true));
    }

    @Test
    void 주를_넘어가는_범위도_채운다() {
        assertThat(ShowDays.parse("금요일 ~ 월요일(19:00)").days()).containsExactly(MONDAY, FRIDAY, SATURDAY, SUNDAY);
    }

    @Test
    void 물결만_있는_덩어리는_건너뛴다() {
        assertThat(ShowDays.parse("월요일(19:00), ~")).isEqualTo(new ShowDays(List.of(MONDAY), false));
        assertThat(ShowDays.parse("~")).isNull();
    }

    @Test
    void 요일도_HOL도_없으면_null이다() {
        assertThat(ShowDays.parse(null)).isNull();
        assertThat(ShowDays.parse(" ")).isNull();
        assertThat(ShowDays.parse("공연 시간 미정")).isNull();
    }
}
