package com.dawnguys.findtheatre.holiday;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dawnguys.findtheatre.common.exception.BusinessException;
import com.dawnguys.findtheatre.common.exception.ErrorCode;
import com.dawnguys.findtheatre.external.holiday.HolidayApiClient;
import com.dawnguys.findtheatre.external.holiday.HolidayApiException;
import com.dawnguys.findtheatre.external.holiday.dto.HolidayApiItem;
import com.dawnguys.findtheatre.holiday.dto.HolidayResponse;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class HolidayServiceTest {

	@Mock
	private HolidayApiClient holidayApiClient;

	@Mock
	private RedisTemplate<String, String> redisTemplate;

	@Mock
	private ValueOperations<String, String> valueOperations;

	private final ObjectMapper objectMapper = JsonMapper.builder().build();

	private HolidayService holidayService;

	@BeforeEach
	void setUp() {
		holidayService = new HolidayService(holidayApiClient, redisTemplate, objectMapper);
	}

	@Test
	void 캐시가_없으면_API에서_받아_날짜순으로_정렬하고_하루_동안_캐시한다() {
		// given: 휴일이 아닌 항목(N)은 거른다.
		when(redisTemplate.opsForValue()).thenReturn(valueOperations);
		when(holidayApiClient.fetchHolidays(2026)).thenReturn(List.of(
				item("20261005", "대체공휴일", "Y"),
				item("20261003", "개천절", "Y"),
				item("20261004", "휴일 아님", "N")));

		// when
		List<HolidayResponse> holidays = holidayService.getHolidays(2026);

		// then
		assertThat(holidays).containsExactly(
				new HolidayResponse(LocalDate.of(2026, 10, 3), "개천절"),
				new HolidayResponse(LocalDate.of(2026, 10, 5), "대체공휴일"));
		verify(valueOperations).set(eq("holidays:2026"), anyString(), eq(Duration.ofDays(1)));
	}

	@Test
	void 캐시가_있으면_API를_부르지_않는다() {
		// given
		when(redisTemplate.opsForValue()).thenReturn(valueOperations);
		when(valueOperations.get("holidays:2026")).thenReturn("[{\"date\":\"2026-10-03\",\"name\":\"개천절\"}]");

		// when
		List<HolidayResponse> holidays = holidayService.getHolidays(2026);

		// then
		assertThat(holidays).containsExactly(new HolidayResponse(LocalDate.of(2026, 10, 3), "개천절"));
		verify(holidayApiClient, never()).fetchHolidays(anyInt());
	}

	@Test
	void API_장애는_503이고_공휴일은_캐시하지_않고_실패를_1분_기록한다() {
		// given
		when(redisTemplate.opsForValue()).thenReturn(valueOperations);
		when(holidayApiClient.fetchHolidays(2026)).thenThrow(new HolidayApiException("인증키 오류"));

		// when & then
		assertThatThrownBy(() -> holidayService.getHolidays(2026))
				.isInstanceOf(BusinessException.class)
				.extracting(e -> ((BusinessException) e).getErrorCode())
				.isEqualTo(ErrorCode.HOLIDAY_FETCH_FAILED);
		verify(valueOperations, never()).set(eq("holidays:2026"), anyString(), any(Duration.class));
		verify(valueOperations).set("holidays:failed:2026", "1", Duration.ofMinutes(1));
	}

	@Test
	void 실패가_기록돼_있으면_API를_부르지_않고_503이다() {
		// given
		when(redisTemplate.opsForValue()).thenReturn(valueOperations);
		when(valueOperations.get(anyString())).thenAnswer(
				invocation -> "holidays:failed:2026".equals(invocation.getArgument(0)) ? "1" : null);

		// when & then
		assertThatThrownBy(() -> holidayService.getHolidays(2026))
				.isInstanceOf(BusinessException.class)
				.extracting(e -> ((BusinessException) e).getErrorCode())
				.isEqualTo(ErrorCode.HOLIDAY_FETCH_FAILED);
		verify(holidayApiClient, never()).fetchHolidays(anyInt());
	}

	@Test
	void 같은_연도를_동시에_요청하면_API는_한_번만_부른다() throws Exception {
		// given: 첫 요청이 API 응답을 기다리는 동안 두 번째 요청이 들어온다.
		when(redisTemplate.opsForValue()).thenReturn(valueOperations);
		CountDownLatch fetching = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		when(holidayApiClient.fetchHolidays(2026)).thenAnswer(invocation -> {
			fetching.countDown();
			release.await();
			return List.of(item("20261003", "개천절", "Y"));
		});
		ExecutorService executor = Executors.newFixedThreadPool(2);
		try {
			// when
			Future<List<HolidayResponse>> first = executor.submit(() -> holidayService.getHolidays(2026));
			assertThat(fetching.await(1, TimeUnit.SECONDS)).isTrue();
			Future<List<HolidayResponse>> second = executor.submit(() -> holidayService.getHolidays(2026));
			awaitWaiter(2026);
			release.countDown();

			// then
			List<HolidayResponse> expected = List.of(new HolidayResponse(LocalDate.of(2026, 10, 3), "개천절"));
			assertThat(first.get(1, TimeUnit.SECONDS)).isEqualTo(expected);
			assertThat(second.get(1, TimeUnit.SECONDS)).isEqualTo(expected);
		} finally {
			executor.shutdownNow();
		}
		verify(holidayApiClient, times(1)).fetchHolidays(2026);
	}

	@Test
	void 연도가_범위를_벗어나면_400이다() {
		for (int year : List.of(1999, 2101)) {
			assertThatThrownBy(() -> holidayService.getHolidays(year))
					.isInstanceOf(BusinessException.class)
					.extracting(e -> ((BusinessException) e).getErrorCode())
					.isEqualTo(ErrorCode.INVALID_YEAR);
		}
		verify(holidayApiClient, never()).fetchHolidays(anyInt());
	}

	/** 진행 중인 요청에 다른 요청이 기다리며 붙을 때까지 기다린다. */
	@SuppressWarnings("unchecked")
	private void awaitWaiter(int year) {
		Map<Integer, CompletableFuture<?>> inFlight =
				(Map<Integer, CompletableFuture<?>>) ReflectionTestUtils.getField(holidayService, "inFlight");
		CompletableFuture<?> running = inFlight.get(year);
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(1);
		while (running.getNumberOfDependents() == 0) {
			assertThat(System.nanoTime()).as("두 번째 요청이 기다리지 않음").isLessThan(deadline);
			Thread.onSpinWait();
		}
	}

	private HolidayApiItem item(String locdate, String dateName, String isHoliday) {
		HolidayApiItem item = new HolidayApiItem();
		ReflectionTestUtils.setField(item, "locdate", locdate);
		ReflectionTestUtils.setField(item, "dateName", dateName);
		ReflectionTestUtils.setField(item, "isHoliday", isHoliday);
		return item;
	}
}
