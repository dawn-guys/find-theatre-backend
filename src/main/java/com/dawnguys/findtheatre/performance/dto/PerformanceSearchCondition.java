package com.dawnguys.findtheatre.performance.dto;

import java.time.LocalDate;
import java.util.List;

public record PerformanceSearchCondition(
                String keyword,
                List<String> genres,
                List<String> areas,      // 시/도 단위 — 예: "서울특별시" (Theatre.sido 매칭)
                List<String> districts,  // 구/군 단위 — 예: "강남구" (Theatre.gugun 매칭)
                String state,
                LocalDate startDate,
                LocalDate endDate) {
}