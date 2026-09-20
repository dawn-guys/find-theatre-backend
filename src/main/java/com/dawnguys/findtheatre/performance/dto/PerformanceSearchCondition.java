package com.dawnguys.findtheatre.performance.dto;

import java.time.LocalDate;
import java.util.List;

public record PerformanceSearchCondition(
                String keyword,
                List<String> genres,
                List<String> areas,
                String state,
                LocalDate startDate,
                LocalDate endDate) {
}