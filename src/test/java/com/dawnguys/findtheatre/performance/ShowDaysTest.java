package com.dawnguys.findtheatre.performance;

import static java.time.DayOfWeek.FRIDAY;
import static java.time.DayOfWeek.MONDAY;
import static java.time.DayOfWeek.SATURDAY;
import static java.time.DayOfWeek.SUNDAY;
import static java.time.DayOfWeek.THURSDAY;
import static java.time.DayOfWeek.TUESDAY;
import static java.time.DayOfWeek.WEDNESDAY;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ShowDaysTest {

    @Test
    void 단일_요일은_그_요일만_돌려준다() {
        assertThat(ShowDays.parse("목요일(19:30)")).containsExactly(THURSDAY);
    }

    @Test
    void 범위와_여러_덩어리를_합쳐_월요일부터_정렬한다() {
        assertThat(ShowDays.parse("토요일 ~ 일요일(14:00,18:30), 화요일(19:30), 수요일 ~ 금요일(19:30)"))
                .containsExactly(TUESDAY, WEDNESDAY, THURSDAY, FRIDAY, SATURDAY, SUNDAY);
    }

    @Test
    void HOL은_요일이_아니라_무시한다() {
        assertThat(ShowDays.parse("HOL(19:30), 토요일(15:00)")).containsExactly(SATURDAY);
    }

    @Test
    void 범위_한쪽이_HOL이면_요일_쪽만_취한다() {
        // 실제 KOPIS 데이터에 있는 형식
        assertThat(ShowDays.parse("월요일 ~ 금요일(10:00,11:10), 토요일 ~ 일요일(11:00,13:00), HOL ~ 토요일(11:00,13:00)"))
                .containsExactly(MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY, SATURDAY, SUNDAY);
        assertThat(ShowDays.parse("HOL ~ 토요일(11:00)")).containsExactly(SATURDAY);
    }

    @Test
    void 주를_넘어가는_범위도_채운다() {
        assertThat(ShowDays.parse("금요일 ~ 월요일(19:00)")).containsExactly(MONDAY, FRIDAY, SATURDAY, SUNDAY);
    }

    @Test
    void 요일을_알_수_없으면_null이다() {
        assertThat(ShowDays.parse(null)).isNull();
        assertThat(ShowDays.parse(" ")).isNull();
        assertThat(ShowDays.parse("HOL(14:00)")).isNull();
        assertThat(ShowDays.parse("공연 시간 미정")).isNull();
    }
}
