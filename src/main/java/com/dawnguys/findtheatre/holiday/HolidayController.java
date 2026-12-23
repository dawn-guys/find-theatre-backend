package com.dawnguys.findtheatre.holiday;

import com.dawnguys.findtheatre.holiday.dto.HolidayResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Holiday", description = "공휴일 조회 API")
@RestController
@RequestMapping("/api/holidays")
@RequiredArgsConstructor
public class HolidayController {

	private final HolidayService holidayService;

	@Operation(summary = "연도별 공휴일 조회",
			description = "그 해의 공휴일(대체공휴일·임시공휴일 포함)을 날짜순으로 반환한다. "
					+ "찜 캘린더에서 showsOnHolidays인 공연을 공휴일에 표시할 때 쓴다. 서버가 저장해 두고 하루마다 새로 받으며, "
					+ "새로 받는 동안이나 공휴일 정보 API 장애 때는 전에 받은 값을 돌려준다.")
	@ApiResponse(responseCode = "200", description = "조회 성공")
	@ApiResponse(responseCode = "400", description = "year가 2000~2100 범위를 벗어남",
			content = @Content(mediaType = "application/problem+json",
					schema = @Schema(implementation = ProblemDetail.class),
					examples = @ExampleObject(value = """
							{
							  "type": "https://showmoa.app/errors/invalid-year",
							  "title": "Invalid Year",
							  "status": 400,
							  "detail": "year는 2000 이상 2100 이하여야 합니다.",
							  "instance": "/api/holidays"
							}""")))
	@ApiResponse(responseCode = "503", description = "저장된 값이 없는 연도인데 공휴일 정보 API가 장애이거나 응답이 늦음",
			content = @Content(mediaType = "application/problem+json",
					schema = @Schema(implementation = ProblemDetail.class),
					examples = @ExampleObject(value = """
							{
							  "type": "https://showmoa.app/errors/holiday-fetch-failed",
							  "title": "Holiday Fetch Failed",
							  "status": 503,
							  "detail": "공휴일 정보를 불러오지 못했습니다. 잠시 후 다시 시도해주세요.",
							  "instance": "/api/holidays"
							}""")))
	@GetMapping
	public ResponseEntity<List<HolidayResponse>> getHolidays(
			@Parameter(description = "연도", example = "2026", required = true)
			@RequestParam int year) {
		return ResponseEntity.ok(holidayService.getHolidays(year));
	}
}
