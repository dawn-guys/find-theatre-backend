package com.dawnguys.findtheatre.holiday;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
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
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.data.redis.RedisSystemException;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class HolidayServiceTest {

	private static final String SAVED_JSON = "[{\"date\":\"2026-10-03\",\"name\":\"개천절\"}]";
	private static final HolidayResponse SAVED = new HolidayResponse(LocalDate.of(2026, 10, 3), "개천절");
	private static final HolidayResponse RENEWED = new HolidayResponse(LocalDate.of(2026, 10, 9), "한글날");

	@Mock
	private HolidayApiClient holidayApiClient;

	@Mock
	private RedisTemplate<String, String> redisTemplate;

	@Mock
	private ValueOperations<String, String> valueOperations;

	private final ObjectMapper objectMapper = JsonMapper.builder().build();

	/** Redis 대역. 저장한 값을 다음 조회에서 돌려준다. 키가 만료된 상태는 그 키를 넣지 않는 것으로 만든다. */
	private final Map<String, String> redis = new ConcurrentHashMap<>();

	private final ExecutorService executor = Executors.newCachedThreadPool();

	private HolidayService holidayService;

	@BeforeEach
	void setUp() {
		lenient().when(redisTemplate.opsForValue()).thenReturn(valueOperations);
		lenient().when(valueOperations.multiGet(anyCollection())).thenAnswer(
				invocation -> invocation.<Collection<String>>getArgument(0).stream().map(redis::get).toList());
		lenient().doAnswer(invocation -> {
			redis.put(invocation.getArgument(0), invocation.getArgument(1));
			return null;
		}).when(valueOperations).set(anyString(), anyString(), any(Duration.class));
		holidayService = new HolidayService(holidayApiClient, redisTemplate, objectMapper, executor);
	}

	@AfterEach
	void tearDown() {
		executor.shutdownNow();
	}

	@Test
	void 저장된_값이_없으면_API에서_받아_날짜순으로_정렬하고_30일_보관하며_하루_동안_새로_받지_않는다() throws Exception {
		// given: 휴일이 아닌 항목(N)은 거른다.
		when(holidayApiClient.fetchHolidays(2026)).thenReturn(List.of(
				item("20261005", "대체공휴일", "Y"),
				item("20261003", "개천절", "Y"),
				item("20261004", "휴일 아님", "N")));

		// when
		List<HolidayResponse> holidays = holidayService.getHolidays(2026);

		// then
		assertThat(holidays).containsExactly(SAVED, new HolidayResponse(LocalDate.of(2026, 10, 5), "대체공휴일"));
		assertThat(holidayService.getHolidays(2026)).isEqualTo(holidays);
		finishBackgroundWork();
		verify(valueOperations).set(eq("holidays:2026"), anyString(), eq(Duration.ofDays(30)));
		verify(valueOperations).set("holidays:fresh:2026", "1", Duration.ofDays(1));
		verify(holidayApiClient, times(1)).fetchHolidays(2026);
	}

	@Test
	void 하루가_지났으면_저장된_값을_바로_돌려주고_뒤에서_새로_받는다() throws Exception {
		// given: 저장된 값은 있고 하루짜리 표시는 만료됐다. API는 아직 응답하지 않는다.
		redis.put("holidays:2026", SAVED_JSON);
		CountDownLatch release = new CountDownLatch(1);
		when(holidayApiClient.fetchHolidays(2026)).thenAnswer(invocation -> {
			release.await();
			return List.of(item("20261009", "한글날", "Y"));
		});

		// when & then: API 응답 전에 저장된 값이 나온다.
		assertThat(holidayService.getHolidays(2026)).containsExactly(SAVED);

		// when & then: API가 응답한 뒤에는 새 값이 나온다.
		release.countDown();
		finishBackgroundWork();
		assertThat(holidayService.getHolidays(2026)).containsExactly(RENEWED);
		verify(holidayApiClient, times(1)).fetchHolidays(2026);
	}

	@Test
	void 하루가_지났는데_API가_장애면_저장된_값을_돌려주고_1분_동안_다시_부르지_않는다() throws Exception {
		// given
		redis.put("holidays:2026", SAVED_JSON);
		when(holidayApiClient.fetchHolidays(2026)).thenThrow(new HolidayApiException("장애"));

		// when & then
		assertThat(holidayService.getHolidays(2026)).containsExactly(SAVED);
		finishBackgroundWork();
		assertThat(holidayService.getHolidays(2026)).containsExactly(SAVED);
		verify(holidayApiClient, times(1)).fetchHolidays(2026);
		verify(valueOperations).set("holidays:failed:2026", "1", Duration.ofMinutes(1));
		verify(valueOperations, never()).set(eq("holidays:2026"), anyString(), any(Duration.class));
	}

	@Test
	void 앱이_종료되는_중이라_새로_받지_못해도_저장된_값은_돌려준다() {
		// given
		redis.put("holidays:2026", SAVED_JSON);
		executor.shutdownNow();

		// when & then
		assertThat(holidayService.getHolidays(2026)).containsExactly(SAVED);
	}

	@Test
	void 받은_값을_Redis에_저장하지_못하면_로그를_남기고_1분_동안_API를_다시_부르지_않는다(CapturedOutput output) {
		// given: Redis가 읽기만 된다. 실패 기록도 Redis에 남길 수 없다.
		useExecutor(Runnable::run);
		redis.put("holidays:2026", SAVED_JSON);
		doThrow(new RedisSystemException("READONLY", null))
				.when(valueOperations).set(anyString(), anyString(), any(Duration.class));
		when(holidayApiClient.fetchHolidays(2026)).thenReturn(List.of(item("20261009", "한글날", "Y")));

		// when & then
		assertThat(holidayService.getHolidays(2026)).containsExactly(SAVED);
		assertThat(holidayService.getHolidays(2026)).containsExactly(SAVED);
		verify(holidayApiClient, times(1)).fetchHolidays(2026);
		assertThat(output).contains("공휴일 갱신 실패: year=2026");

		// when & then: 1분이 지나면 다시 받는다.
		passRetryWait(2026);
		assertThat(holidayService.getHolidays(2026)).containsExactly(SAVED);
		verify(holidayApiClient, times(2)).fetchHolidays(2026);
	}

	@Test
	void 스레드를_만들지_못해도_그_연도를_나중에_다시_받는다() {
		// given
		useExecutor(task -> {
			throw new Error("unable to create native thread"); // OutOfMemoryError는 JUnit이 실행을 멈춘다.
		});
		redis.put("holidays:2026", SAVED_JSON);

		// when & then
		assertThat(holidayService.getHolidays(2026)).containsExactly(SAVED);
		assertThat((Map<?, ?>) ReflectionTestUtils.getField(holidayService, "inFlight")).isEmpty();
	}

	@Test
	void 앱이_종료되는_중인데_저장된_값이_없으면_503이다() {
		// given
		executor.shutdownNow();

		// when & then
		assertFetchFailed();
	}

	@Test
	void 저장된_값이_없는데_API가_장애면_503이고_공휴일은_저장하지_않고_실패를_1분_기록한다() {
		// given
		when(holidayApiClient.fetchHolidays(2026)).thenThrow(new HolidayApiException("인증키 오류"));

		// when & then
		assertFetchFailed();
		verify(valueOperations, never()).set(eq("holidays:2026"), anyString(), any(Duration.class));
		verify(valueOperations).set("holidays:failed:2026", "1", Duration.ofMinutes(1));
	}

	@Test
	void 응답을_해석하지_못해도_API_장애로_기록한다() {
		// given: 기록하지 않으면 요청마다 API를 다시 부르게 된다.
		when(holidayApiClient.fetchHolidays(2026)).thenReturn(List.of(item("2026-10-03", "개천절", "Y")));

		// when & then
		assertFetchFailed();
		verify(valueOperations).set("holidays:failed:2026", "1", Duration.ofMinutes(1));
	}

	@Test
	void 실패가_기록돼_있으면_API를_부르지_않고_503이다() throws Exception {
		// given
		redis.put("holidays:failed:2026", "1");

		// when & then
		assertFetchFailed();
		finishBackgroundWork();
		verify(holidayApiClient, never()).fetchHolidays(anyInt());
	}

	@Test
	void 저장된_값이_없고_API가_늦으면_5초까지만_기다리고_늦게_받은_값은_저장한다() throws Exception {
		// given
		CountDownLatch release = new CountDownLatch(1);
		when(holidayApiClient.fetchHolidays(2026)).thenAnswer(invocation -> {
			release.await();
			return List.of(item("20261009", "한글날", "Y"));
		});

		// when & then
		long startedAt = System.nanoTime();
		assertFetchFailed();
		assertThat(Duration.ofNanos(System.nanoTime() - startedAt))
				.isBetween(Duration.ofMillis(4900), Duration.ofMillis(6500));

		// when & then
		release.countDown();
		finishBackgroundWork();
		assertThat(holidayService.getHolidays(2026)).containsExactly(RENEWED);
	}

	@Test
	void 같은_연도를_동시에_요청하면_API는_한_번만_부른다() throws Exception {
		// given: 첫 요청이 API 응답을 기다리는 동안 두 번째 요청이 들어온다.
		CountDownLatch fetching = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		when(holidayApiClient.fetchHolidays(2026)).thenAnswer(invocation -> {
			fetching.countDown();
			release.await();
			return List.of(item("20261003", "개천절", "Y"));
		});

		// when
		Future<List<HolidayResponse>> first = executor.submit(() -> holidayService.getHolidays(2026));
		assertThat(fetching.await(1, TimeUnit.SECONDS)).isTrue();
		Future<List<HolidayResponse>> second = executor.submit(() -> holidayService.getHolidays(2026));
		awaitWaiters(2026, 2);
		release.countDown();

		// then
		assertThat(first.get(1, TimeUnit.SECONDS)).containsExactly(SAVED);
		assertThat(second.get(1, TimeUnit.SECONDS)).containsExactly(SAVED);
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

	private void useExecutor(Executor replacement) {
		holidayService = new HolidayService(holidayApiClient, redisTemplate, objectMapper, replacement);
	}

	/** 메모리에 남긴 실패 시각을 재시도 대기 시간보다 앞으로 옮긴다. */
	@SuppressWarnings("unchecked")
	private void passRetryWait(int year) {
		Map<Integer, Long> failures =
				(Map<Integer, Long>) ReflectionTestUtils.getField(holidayService, "unrecordedFailures");
		failures.computeIfPresent(year, (key, failedAt) -> failedAt - Duration.ofMinutes(1).toNanos());
	}

	private void assertFetchFailed() {
		assertThatThrownBy(() -> holidayService.getHolidays(2026))
				.isInstanceOf(BusinessException.class)
				.extracting(e -> ((BusinessException) e).getErrorCode())
				.isEqualTo(ErrorCode.HOLIDAY_FETCH_FAILED);
	}

	/** 뒤에서 도는 작업이 끝날 때까지 기다린다. 이후에는 새 작업을 받지 않는다. */
	private void finishBackgroundWork() throws InterruptedException {
		executor.shutdown();
		assertThat(executor.awaitTermination(1, TimeUnit.SECONDS)).isTrue();
	}

	/** 진행 중인 작업에 요청 count개가 기다리며 붙을 때까지 기다린다. 작업에는 정리용 콜백 하나가 항상 붙어 있다. */
	@SuppressWarnings("unchecked")
	private void awaitWaiters(int year, int count) {
		Map<Integer, CompletableFuture<?>> inFlight =
				(Map<Integer, CompletableFuture<?>>) ReflectionTestUtils.getField(holidayService, "inFlight");
		CompletableFuture<?> running = inFlight.get(year);
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(1);
		while (running.getNumberOfDependents() < count + 1) {
			assertThat(System.nanoTime()).as("요청이 기다리지 않음").isLessThan(deadline);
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
