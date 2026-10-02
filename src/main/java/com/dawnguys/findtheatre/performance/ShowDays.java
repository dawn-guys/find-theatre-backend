package com.dawnguys.findtheatre.performance;

import java.time.DayOfWeek;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * KOPIS 공연시간 안내(dtguidance)에서 뽑아낸 공연 요일과 공휴일 공연 여부.
 *
 * <p>원문은 "화요일 ~ 금요일(19:30), 토요일 ~ 일요일(14:00,18:00), HOL(14:00)"처럼
 * "요일[ ~ 요일](시각,...)" 덩어리를 ", "로 이어 붙인 형태다. 시각은 쓰지 않으므로 괄호 안은 버린다.
 * HOL은 공휴일이다. "HOL ~ 토요일"처럼 범위 한쪽이 HOL이면 범위로 펼치지 않고 "공휴일과 토요일"로 읽는다.
 *
 * @param days 월요일부터 일요일 순으로 정렬한 공연 요일. HOL만 있으면 빈 목록이다.
 * @param holidays 공휴일에도 공연하는지(HOL 포함 여부)
 */
public record ShowDays(List<DayOfWeek> days, boolean holidays) {

    private static final String HOLIDAY = "HOL";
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

    /**
     * 안내가 없거나 요일도 HOL도 하나 못 찾으면 null을 돌려준다. "공연하는 날을 알 수 없음"을
     * "요일 공연 없음(공휴일만)"과 구분하기 위해서다.
     */
    public static ShowDays parse(String showTimeGuidance) {
        if (showTimeGuidance == null || showTimeGuidance.isBlank()) {
            return null;
        }
        Set<DayOfWeek> days = EnumSet.noneOf(DayOfWeek.class);
        boolean holidays = false;
        for (String chunk : TIMES.matcher(showTimeGuidance).replaceAll("").split(",")) {
            String[] ends = RANGE.split(chunk.trim());
            // "~"만 있는 덩어리는 split이 빈 배열을 돌려준다. 안내 하나가 깨졌다고 캘린더 전체를 실패시키지 않는다.
            if (ends.length == 0) {
                continue;
            }
            String first = ends[0].trim();
            String last = ends[ends.length - 1].trim();
            holidays |= HOLIDAY.equals(first) || HOLIDAY.equals(last);

            DayOfWeek from = dayOf(first);
            DayOfWeek to = dayOf(last);
            if (from != null && to != null) {
                addRange(days, from, to);
            } else if (from != null) {
                days.add(from);
            } else if (to != null) {
                days.add(to);
            }
        }
        if (days.isEmpty() && !holidays) {
            return null;
        }
        return new ShowDays(List.copyOf(days), holidays);
    }

    private static DayOfWeek dayOf(String token) {
        Matcher matcher = DAY.matcher(token);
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
