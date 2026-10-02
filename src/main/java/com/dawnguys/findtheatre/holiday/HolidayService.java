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
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * 공휴일 조회. 공휴일은 DB에 두지 않고 특일 정보 API에서 받아 Redis에 연 단위로 캐시한다.
 * 임시공휴일은 임박해서 발표되기도 하므로 캐시는 하루만 둔다.
 *
 * <p>공개 API라 호출 한도가 있어서 두 가지를 막는다. 캐시가 빈 순간 같은 연도 요청이 몰리면 한 요청만 API를
 * 부르고 나머지는 그 결과를 기다린다(인스턴스 단위). API가 실패하면 잠깐 실패를 기록해 두고 그동안은 API를
 * 부르지 않고 바로 실패를 돌려준다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class HolidayService {

	public static final int MIN_YEAR = 2000;
	public static final int MAX_YEAR = 2100;

	private static final String CACHE_PREFIX = "holidays:";
	private static final Duration CACHE_TTL = Duration.ofDays(1);
	private static final String FAILURE_PREFIX = "holidays:failed:";
	private static final Duration FAILURE_TTL = Duration.ofMinutes(1);
	private static final TypeReference<List<HolidayResponse>> HOLIDAYS_TYPE = new TypeReference<>() {
	};

	private final HolidayApiClient holidayApiClient;
	private final RedisTemplate<String, String> redisTemplate;
	private final ObjectMapper objectMapper;
	private final ConcurrentMap<Integer, CompletableFuture<List<HolidayResponse>>> inFlight = new ConcurrentHashMap<>();

	/**
	 * 날짜순으로 정렬한 그 해의 공휴일. 연도 범위를 막아 두는 이유는 아무 연도나 받으면 캐시에 없는 키마다
	 * 외부 API를 부르게 되기 때문이다(공휴일이 없는 해도 빈 목록으로 캐시한다).
	 */
	public List<HolidayResponse> getHolidays(int year) {
		if (year < MIN_YEAR || year > MAX_YEAR) {
			throw new BusinessException(ErrorCode.INVALID_YEAR);
		}
		List<HolidayResponse> cached = readCache(year);
		if (cached != null) {
			return cached;
		}

		CompletableFuture<List<HolidayResponse>> mine = new CompletableFuture<>();
		CompletableFuture<List<HolidayResponse>> running = inFlight.putIfAbsent(year, mine);
		if (running != null) {
			return await(running);
		}
		try {
			List<HolidayResponse> holidays = load(year);
			mine.complete(holidays);
			return holidays;
		} catch (RuntimeException e) {
			mine.completeExceptionally(e);
			throw e;
		} finally {
			inFlight.remove(year, mine);
		}
	}

	private List<HolidayResponse> load(int year) {
		// 캐시를 확인한 사이에 앞선 요청이 끝나며 캐시를 채웠을 수 있다.
		List<HolidayResponse> cached = readCache(year);
		if (cached != null) {
			return cached;
		}
		if (redisTemplate.opsForValue().get(FAILURE_PREFIX + year) != null) {
			throw new BusinessException(ErrorCode.HOLIDAY_FETCH_FAILED);
		}

		List<HolidayResponse> holidays = fetch(year);
		redisTemplate.opsForValue().set(CACHE_PREFIX + year, objectMapper.writeValueAsString(holidays), CACHE_TTL);
		return holidays;
	}

	private List<HolidayResponse> readCache(int year) {
		String cached = redisTemplate.opsForValue().get(CACHE_PREFIX + year);
		return cached != null ? objectMapper.readValue(cached, HOLIDAYS_TYPE) : null;
	}

	private List<HolidayResponse> await(CompletableFuture<List<HolidayResponse>> running) {
		try {
			return running.join();
		} catch (CompletionException e) {
			if (e.getCause() instanceof RuntimeException cause) {
				throw cause;
			}
			throw e;
		}
	}

	private List<HolidayResponse> fetch(int year) {
		List<HolidayApiItem> items;
		try {
			items = holidayApiClient.fetchHolidays(year);
		} catch (Exception e) {
			log.warn("공휴일 조회 실패: year={}", year, e);
			redisTemplate.opsForValue().set(FAILURE_PREFIX + year, "1", FAILURE_TTL);
			throw new BusinessException(ErrorCode.HOLIDAY_FETCH_FAILED);
		}
		return items.stream()
				.filter(HolidayApiItem::isHolidayYes)
				.map(item -> new HolidayResponse(
						LocalDate.parse(item.getLocdate(), DateTimeFormatter.BASIC_ISO_DATE), item.getDateName()))
				.sorted(Comparator.comparing(HolidayResponse::date))
				.toList();
	}
}
