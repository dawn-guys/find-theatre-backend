package com.dawnguys.findtheatre.holiday;

import com.dawnguys.findtheatre.common.exception.BusinessException;
import com.dawnguys.findtheatre.common.exception.ErrorCode;
import com.dawnguys.findtheatre.external.holiday.HolidayApiClient;
import com.dawnguys.findtheatre.external.holiday.dto.HolidayApiItem;
import com.dawnguys.findtheatre.holiday.dto.HolidayResponse;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * 공휴일 조회. 공휴일은 DB에 두지 않고 특일 정보 API에서 받아 Redis에 연 단위로 저장한다.
 *
 * <p>찜 캘린더와 홈은 공휴일을 받아야 화면을 그리므로, 사용자 요청이 외부 API를 기다리지 않게 한다. 임시공휴일은
 * 임박해서 발표되기도 해서 하루가 지나면 새로 받지만, 저장된 값을 먼저 돌려주고 뒤에서 받는다. 외부 API가 느리거나
 * 장애여도 전에 받은 값이 나간다. 저장된 값이 없는 연도만 기다리고, 그때도 MAX_WAIT까지만 기다린다. 받아 오는 작업은
 * 계속되므로 늦게라도 성공하면 다음 요청부터 쓴다.
 *
 * <p>공개 API라 호출 한도가 있어서 두 가지를 막는다. 같은 연도는 한 번에 하나만 받아 온다(인스턴스 단위). 실패하면
 * 잠깐 기록해 두고 그동안은 API를 부르지 않는다. 이 기록은 Redis에 두지만, Redis에 쓰지 못하는 실패는 메모리에 남긴다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class HolidayService {

	public static final int MIN_YEAR = 2000;
	public static final int MAX_YEAR = 2100;

	private static final String CACHE_PREFIX = "holidays:";
	private static final Duration CACHE_TTL = Duration.ofDays(30);
	/** 이 키가 있는 동안은 저장된 값을 새로 받지 않는다. */
	private static final String FRESH_PREFIX = "holidays:fresh:";
	private static final Duration FRESH_TTL = Duration.ofDays(1);
	private static final String FAILURE_PREFIX = "holidays:failed:";
	private static final Duration FAILURE_TTL = Duration.ofMinutes(1);
	/** 저장된 값이 없을 때 사용자가 기다리는 최대 시간. 개발 서버에서는 외부 API가 정상이어도 받아 오는 데 4초쯤 걸린다. */
	private static final Duration MAX_WAIT = Duration.ofSeconds(5);
	private static final TypeReference<List<HolidayResponse>> HOLIDAYS_TYPE = new TypeReference<>() {
	};

	private final HolidayApiClient holidayApiClient;
	private final RedisTemplate<String, String> redisTemplate;
	private final ObjectMapper objectMapper;
	private final Executor applicationTaskExecutor;
	private final ConcurrentMap<Integer, CompletableFuture<List<HolidayResponse>>> inFlight = new ConcurrentHashMap<>();
	/** Redis에 남기지 못한 실패의 시각(System.nanoTime). FAILURE_TTL이 지날 때까지 그 연도를 다시 받지 않는다. */
	private final ConcurrentMap<Integer, Long> unrecordedFailures = new ConcurrentHashMap<>();

	/**
	 * 날짜순으로 정렬한 그 해의 공휴일. 연도 범위를 막아 두는 이유는 아무 연도나 받으면 캐시에 없는 키마다
	 * 외부 API를 부르게 되기 때문이다(공휴일이 없는 해도 빈 목록으로 캐시한다).
	 */
	public List<HolidayResponse> getHolidays(int year) {
		if (year < MIN_YEAR || year > MAX_YEAR) {
			throw new BusinessException(ErrorCode.INVALID_YEAR);
		}
		Saved saved = read(year);
		if (saved.holidays() == null) {
			if (saved.failedRecently()) {
				throw new BusinessException(ErrorCode.HOLIDAY_FETCH_FAILED);
			}
			return await(refresh(year));
		}
		if (saved.needsRefresh()) {
			refresh(year);
		}
		return saved.holidays();
	}

	/** 뒤에서 새로 받는다. 같은 연도를 이미 받는 중이면 그 작업을 돌려준다. */
	private CompletableFuture<List<HolidayResponse>> refresh(int year) {
		CompletableFuture<List<HolidayResponse>> mine = new CompletableFuture<>();
		CompletableFuture<List<HolidayResponse>> running = inFlight.putIfAbsent(year, mine);
		if (running != null) {
			return running;
		}
		mine.whenComplete((holidays, error) -> inFlight.remove(year, mine));
		try {
			applicationTaskExecutor.execute(() -> {
				try {
					mine.complete(load(year));
				} catch (Throwable e) {
					fail(year, mine, e);
				}
			});
		} catch (Throwable e) {
			// 앱이 종료되는 중이거나 스레드를 만들지 못했다. 저장된 값이 있는 요청까지 실패시키지 않는다.
			fail(year, mine, e);
		}
		return mine;
	}

	/** 저장된 값이 있는 요청은 작업 결과를 보지 않으므로, 실패를 여기서 남기지 않으면 아무도 모른다. */
	private void fail(int year, CompletableFuture<List<HolidayResponse>> running, Throwable error) {
		try {
			// BusinessException은 fetch()가 이미 로그와 Redis에 남긴 실패다.
			if (!(error instanceof BusinessException)) {
				unrecordedFailures.put(year, System.nanoTime());
				log.warn("공휴일 갱신 실패: year={}", year, error);
			}
		} finally { // 완료되지 않은 채 inFlight에 남으면 그 연도는 다시 받지 못한다.
			running.completeExceptionally(error);
		}
	}

	private boolean failedWithoutRecord(int year) {
		Long failedAt = unrecordedFailures.get(year);
		return failedAt != null && System.nanoTime() - failedAt < FAILURE_TTL.toNanos();
	}

	private List<HolidayResponse> load(int year) {
		// 저장된 값을 확인한 사이에 앞선 작업이 끝나며 새 값이나 실패를 기록했을 수 있다.
		Saved saved = read(year);
		if (saved.holidays() != null && !saved.needsRefresh()) {
			return saved.holidays();
		}
		if (saved.failedRecently() || failedWithoutRecord(year)) {
			throw new BusinessException(ErrorCode.HOLIDAY_FETCH_FAILED);
		}

		List<HolidayResponse> holidays = fetch(year);
		redisTemplate.opsForValue().set(CACHE_PREFIX + year, objectMapper.writeValueAsString(holidays), CACHE_TTL);
		redisTemplate.opsForValue().set(FRESH_PREFIX + year, "1", FRESH_TTL);
		return holidays;
	}

	private Saved read(int year) {
		List<String> values = redisTemplate.opsForValue()
				.multiGet(List.of(CACHE_PREFIX + year, FRESH_PREFIX + year, FAILURE_PREFIX + year));
		String holidays = values.get(0);
		return new Saved(
				holidays != null ? objectMapper.readValue(holidays, HOLIDAYS_TYPE) : null,
				values.get(1) != null,
				values.get(2) != null);
	}

	private List<HolidayResponse> await(CompletableFuture<List<HolidayResponse>> running) {
		try {
			return running.get(MAX_WAIT.toMillis(), TimeUnit.MILLISECONDS);
		} catch (TimeoutException e) {
			throw new BusinessException(ErrorCode.HOLIDAY_FETCH_FAILED);
		} catch (ExecutionException e) {
			// 원인은 fetch()나 fail()이 로그로 남겼다.
			throw new BusinessException(ErrorCode.HOLIDAY_FETCH_FAILED);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new BusinessException(ErrorCode.HOLIDAY_FETCH_FAILED);
		}
	}

	private List<HolidayResponse> fetch(int year) {
		try {
			return holidayApiClient.fetchHolidays(year).stream()
					.filter(HolidayApiItem::isHolidayYes)
					.map(item -> new HolidayResponse(
							LocalDate.parse(item.getLocdate(), DateTimeFormatter.BASIC_ISO_DATE), item.getDateName()))
					.sorted(Comparator.comparing(HolidayResponse::date))
					.toList();
		} catch (Exception e) {
			log.warn("공휴일 조회 실패: year={}", year, e);
			redisTemplate.opsForValue().set(FAILURE_PREFIX + year, "1", FAILURE_TTL);
			throw new BusinessException(ErrorCode.HOLIDAY_FETCH_FAILED);
		}
	}

	/** @param holidays 저장된 공휴일. 없으면 null이다(공휴일이 없는 해는 빈 목록). */
	private record Saved(List<HolidayResponse> holidays, boolean fresh, boolean failedRecently) {

		boolean needsRefresh() {
			return !fresh && !failedRecently;
		}
	}
}
