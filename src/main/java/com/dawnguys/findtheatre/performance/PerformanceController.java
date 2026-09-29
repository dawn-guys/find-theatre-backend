package com.dawnguys.findtheatre.performance;

import com.dawnguys.findtheatre.config.SwaggerConfig;
import com.dawnguys.findtheatre.performance.dto.AreaResponse;
import com.dawnguys.findtheatre.performance.dto.PerformanceListResponse;
import com.dawnguys.findtheatre.performance.dto.PerformanceResponse;
import com.dawnguys.findtheatre.performance.dto.PerformanceSearchCondition;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Performance", description = "공연 조회/검색 API")
@RestController
@RequestMapping("/api/performances")
@RequiredArgsConstructor
public class PerformanceController {

        private final PerformanceService performanceService;

        @Operation(summary = "공연 목록 조회")
        @GetMapping
        public ResponseEntity<Page<PerformanceListResponse>> getPerformances(Pageable pageable) {
                return ResponseEntity.ok(performanceService.getPerformances(pageable));
        }

        // 로그인은 선택이지만, 토큰을 보내야 isWished가 채워지므로 자물쇠를 붙인다.
        @Operation(summary = "공연 단건 조회", description = "로그인 선택. isWished: 로그인 사용자가 찜한 공연인지 여부. 비로그인이면 false.")
        @SecurityRequirement(name = SwaggerConfig.BEARER_AUTH)
        @GetMapping("/{id}")
        public ResponseEntity<PerformanceResponse> getPerformance(
                        @PathVariable Long id,
                        @AuthenticationPrincipal Long userId) {
                return ResponseEntity.ok(performanceService.getPerformance(id, userId));
        }

        @Operation(summary = "공연 검색/필터")
        @GetMapping("/search")
        public ResponseEntity<Page<PerformanceListResponse>> searchPerformances(
                        @RequestParam(required = false) String keyword,
                        @RequestParam(required = false) List<String> genres,
                        @RequestParam(required = false) List<String> areas,
                        @RequestParam(required = false) List<String> districts,
                        @RequestParam(required = false) String state,
                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
                        Pageable pageable) {
                PerformanceSearchCondition condition = new PerformanceSearchCondition(keyword, genres, areas, districts,
                                state,
                                startDate, endDate);
                return ResponseEntity.ok(performanceService.searchPerformances(condition, pageable));
        }

        @Operation(summary = "인기 있는 공연 순위 조회", description = "찜 개수 기준 상위 5개 공연. 동점이면 공연 시작일이 빠른 순.")
        @GetMapping("/popular")
        public ResponseEntity<List<PerformanceListResponse>> getPopularPerformances() {
                return ResponseEntity.ok(performanceService.getPopularPerformances());
        }

        @Operation(summary = "지역(시/도-구/군) 목록 조회", description = "공연 검색 필터에 쓸 시/도, 구/군 목록. 실제 공연이 있는 지역만 반환한다. "
                        + "areas/districts 검색 파라미터에는 이 API가 내려주는 값을 그대로 사용해야 한다.")

        @GetMapping("/areas")
        public ResponseEntity<List<AreaResponse>> getAreas() {
                return ResponseEntity.ok(performanceService.getAreas());
        }
}