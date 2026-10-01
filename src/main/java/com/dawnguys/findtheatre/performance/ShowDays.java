package com.dawnguys.findtheatre.performance;

import java.time.DayOfWeek;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * KOPIS 공연시간 안내(dtguidance)에서 공연하는 요일만 뽑아낸다.
 *
 * <p>원문은 "화요일 ~ 금요일(19:30), 토요일 ~ 일요일(14:00,18:00), HOL(14:00)"처럼
 * "요일[ ~ 요일](시각,...)" 덩어리를 ", "로 이어 붙인 형태다. 시각은 쓰지 않으므로 괄호 안은 버린다.
 * HOL(공휴일)은 요일이 아니라 무시하고, "HOL ~ 토요일"처럼 범위 한쪽이 HOL이면 요일 쪽만 취한다.
 */
public final class ShowDays {

    private static final Pattern TIMES = Pattern.compile("\\([^)]*\\)");
    private static final Pattern RANGE = Pattern.compile("\\s*~\\s*");
    private static final Pattern DAY = Pattern.compile("([월화수목금토일])요일");

    private static final Map<String, DayOfWeek> DAYS = Map.of(
            "월", DayOfWeek.MONDAY,
            "화", DayOfWeek.TUESDAY,
            "수", DayOfWeek.WEDNESDAY,
            "목", DayOfWeek.THURSDAY,
            "금", DayOfWeek.FRIDAY,
            "토", DayOfWeek.SATURDAY,
            "일", DayOfWeek.SUNDAY);

    private ShowDays() {
    }

    /**
     * 월요일부터 일요일 순으로 정렬한 공연 요일. 안내가 없거나 요일을 하나도 못 찾으면(HOL만 있는 경우 등)
     * null을 돌려준다. 빈 목록이 "공연하는 요일이 없다"로 읽히지 않도록, "알 수 없음"은 null로 구분한다.
     */
    public static List<DayOfWeek> parse(String showTimeGuidance) {
        if (showTimeGuidance == null || showTimeGuidance.isBlank()) {
            return null;
        }
        Set<DayOfWeek> days = EnumSet.noneOf(DayOfWeek.class);
        for (String chunk : TIMES.matcher(showTimeGuidance).replaceAll("").split(",")) {
            String[] ends = RANGE.split(chunk.trim());
            DayOfWeek from = dayOf(ends[0]);
            DayOfWeek to = ends.length > 1 ? dayOf(ends[ends.length - 1]) : null;
            if (from != null && to != null) {
                addRange(days, from, to);
            } else if (from != null) {
                days.add(from);
            } else if (to != null) {
                days.add(to);
            }
        }
        return days.isEmpty() ? null : List.copyOf(days);
    }

    private static DayOfWeek dayOf(String token) {
        Matcher matcher = DAY.matcher(token.trim());
        return matcher.matches() ? DAYS.get(matcher.group(1)) : null;
    }

    /** "금요일 ~ 월요일"처럼 주를 넘어가는 범위도 순서대로 채운다. */
    private static void addRange(Set<DayOfWeek> days, DayOfWeek from, DayOfWeek to) {
        DayOfWeek day = from;
        days.add(day);
        while (day != to) {
            day = day.plus(1);
            days.add(day);
        }
    }
}
