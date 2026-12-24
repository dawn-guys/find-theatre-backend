package com.dawnguys.findtheatre.wishlist;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dawnguys.findtheatre.performance.Performance;
import com.dawnguys.findtheatre.performance.PerformanceRepository;
import com.dawnguys.findtheatre.performance.PerformanceStatus;
import com.dawnguys.findtheatre.support.MutableClock;
import com.dawnguys.findtheatre.theatre.Theatre;
import com.dawnguys.findtheatre.theatre.TheatreRepository;
import com.dawnguys.findtheatre.user.User;
import com.dawnguys.findtheatre.user.UserRepository;
import com.jayway.jsonpath.JsonPath;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * 실제 보안 필터 체인을 붙여서, 비로그인 응답 형식과 "다른 사용자의 찜이 섞이지 않는지"를 확인한다.
 * JWT를 직접 만들지 않고, JwtAuthenticationFilter가 넣는 것과 같은 principal(Long userId)을 주입한다.
 */
@SpringBootTest(properties = "spring.main.allow-bean-definition-overriding=true")
@ActiveProfiles({"local", "test"})
class WishlistControllerTest {

	private static final LocalDate TODAY = LocalDate.of(2026, 9, 28);

	@TestConfiguration
	static class FixedClockConfig {

		@Bean
		Clock clock() {
			return new MutableClock(TODAY.atTime(10, 0).atZone(PerformanceStatus.ZONE).toInstant(),
					PerformanceStatus.ZONE);
		}
	}

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private WishlistRepository wishlistRepository;

	@Autowired
	private PerformanceRepository performanceRepository;

	@Autowired
	private TheatreRepository theatreRepository;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private Clock clock;

	private MockMvc mockMvc;
	private Theatre theatre;
	private User user;
	private User otherUser;
	private final List<Performance> performances = new ArrayList<>();

	@BeforeEach
	void setUp() {
		mockMvc = MockMvcBuilders.webAppContextSetup(context)
				.apply(org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity())
				.build();
		theatre = theatreRepository.save(Theatre.builder().kopisId("FC-WISH-API").name("찜API극장").build());
		user = userRepository.save(new User("wish-api-owner@example.com", "encoded"));
		otherUser = userRepository.save(new User("wish-api-other@example.com", "encoded"));
	}

	@AfterEach
	void tearDown() {
		// API 호출로 생긴 찜까지 지워야 공연을 삭제할 수 있다(FK). 이 테스트가 만든 조합만 훑는다.
		for (Performance performance : performances) {
			for (User owner : List.of(user, otherUser)) {
				wishlistRepository.findByUserIdAndPerformanceId(owner.getId(), performance.getId())
						.ifPresent(wishlistRepository::delete);
			}
		}
		performanceRepository.deleteAll(performances);
		theatreRepository.delete(theatre);
		userRepository.deleteAll(List.of(user, otherUser));
	}

	@Test
	void 비로그인_찜_목록_조회는_RFC_9457_형식의_401을_돌려준다() throws Exception {
		mockMvc.perform(get("/api/wishlists"))
				.andExpect(status().isUnauthorized())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.type").value("https://showmoa.app/errors/unauthorized"))
				.andExpect(jsonPath("$.title").value("Unauthorized"))
				.andExpect(jsonPath("$.status").value(401))
				.andExpect(jsonPath("$.detail").value("인증이 필요합니다. 로그인 후 다시 시도해주세요."))
				.andExpect(jsonPath("$.instance").value("/api/wishlists"));
	}

	@Test
	void 비로그인_찜_추가도_RFC_9457_형식의_401을_돌려준다() throws Exception {
		Performance performance = performance("PF-401", TODAY, TODAY.plusDays(1), false);

		mockMvc.perform(post("/api/performances/{id}/wishlist", performance.getId()))
				.andExpect(status().isUnauthorized())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.status").value(401))
				.andExpect(jsonPath("$.instance").value("/api/performances/" + performance.getId() + "/wishlist"));
	}

	@Test
	void 찜_추가는_201_중복은_409_없는_공연은_404다() throws Exception {
		Performance performance = performance("PF-201", TODAY, TODAY.plusDays(1), false);

		// 201 본문은 찜 목록 항목과 같은 스키마다. 프론트가 이걸 그대로 목록에 끼워 넣는다.
		mockMvc.perform(asUser(post("/api/performances/{id}/wishlist", performance.getId()), user))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.performanceId").value(performance.getId()))
				.andExpect(jsonPath("$.name").value("PF-201"))
				.andExpect(jsonPath("$.status").value("ONGOING"))
				.andExpect(jsonPath("$.isWished").value(true))
				.andExpect(jsonPath("$.wished").doesNotExist())
				.andExpect(jsonPath("$.wishedAt").exists());

		mockMvc.perform(asUser(post("/api/performances/{id}/wishlist", performance.getId()), user))
				.andExpect(status().isConflict())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.type").value("https://showmoa.app/errors/wishlist-already-exists"))
				.andExpect(jsonPath("$.detail").value("이미 찜한 공연입니다."));

		mockMvc.perform(asUser(post("/api/performances/{id}/wishlist", 99999999L), user))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.type").value("https://showmoa.app/errors/performance-not-found"));
	}

	@Test
	void 찜_추가_응답의_wishedAt은_찜_목록에서_조회한_값과_같다() throws Exception {
		// given: DB는 마이크로초까지만 저장하므로, 시계에 그보다 작은 자리가 있을 때 두 응답이 어긋날 수 있다.
		Performance performance = performance("PF-WISHED-AT", TODAY, TODAY.plusDays(1), false);
		Duration subSecond = Duration.ofNanos(44_966_537);
		((MutableClock) clock).advance(subSecond);

		// when
		String created = mockMvc.perform(asUser(post("/api/performances/{id}/wishlist", performance.getId()), user))
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		String wishedAt = JsonPath.read(created, "$.wishedAt");
		// 시계 빈은 다른 테스트와 함께 쓰므로 초 단위로 떨어지게 되돌려 둔다.
		((MutableClock) clock).advance(Duration.ofSeconds(1).minus(subSecond));

		// then
		mockMvc.perform(asUser(get("/api/wishlists"), user))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[0].performanceId").value(performance.getId()))
				.andExpect(jsonPath("$.content[0].wishedAt").value(wishedAt));
	}

	@Test
	void 찜_취소는_204_찜하지_않은_공연은_404다() throws Exception {
		Performance performance = performance("PF-204", TODAY, TODAY.plusDays(1), false);
		wish(user, performance);

		mockMvc.perform(asUser(delete("/api/performances/{id}/wishlist", performance.getId()), user))
				.andExpect(status().isNoContent())
				.andExpect(content().string(""));

		mockMvc.perform(asUser(delete("/api/performances/{id}/wishlist", performance.getId()), user))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.type").value("https://showmoa.app/errors/wishlist-not-found"))
				.andExpect(jsonPath("$.detail").value("찜하지 않은 공연입니다."));
	}

	/**
	 * 프론트가 낙관적 업데이트를 되돌릴지 판단하려면 두 404를 type으로 구분할 수 있어야 한다.
	 * 이미 찜이 없는 것(되돌리지 않음)과 공연 자체가 없는 것(되돌림)은 다른 상황이다.
	 */
	@Test
	void 찜_취소_404는_이미_찜이_없는_경우와_공연이_없는_경우를_type으로_구분한다() throws Exception {
		Performance performance = performance("PF-404-SPLIT", TODAY, TODAY.plusDays(1), false);

		mockMvc.perform(asUser(delete("/api/performances/{id}/wishlist", performance.getId()), user))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.type").value("https://showmoa.app/errors/wishlist-not-found"));

		mockMvc.perform(asUser(delete("/api/performances/{id}/wishlist", 99999999L), user))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.type").value("https://showmoa.app/errors/performance-not-found"))
				.andExpect(jsonPath("$.detail").value("존재하지 않는 공연입니다."));
	}

	@Test
	void 다른_사용자가_찜한_공연은_내_찜_목록과_캘린더에_나오지_않는다() throws Exception {
		Performance mine = performance("PF-MINE", TODAY, TODAY.plusDays(1), false);
		Performance theirs = performance("PF-THEIRS", TODAY, TODAY.plusDays(1), false);
		wish(user, mine);
		wish(otherUser, theirs);

		mockMvc.perform(asUser(get("/api/wishlists"), user))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(1))
				.andExpect(jsonPath("$.content[0].name").value("PF-MINE"));

		mockMvc.perform(asUser(get("/api/wishlists/calendar").param("month", "2026-09"), user))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(1))
				.andExpect(jsonPath("$[0].name").value("PF-MINE"));
	}

	@Test
	void 캘린더는_공연시간_안내에서_뽑은_공연_요일을_내려준다() throws Exception {
		Performance performance = performanceRepository.save(Performance.builder()
				.kopisId("PF-API-SHOW-DAYS")
				.name("PF-SHOW-DAYS")
				.genre("연극")
				.startDate(TODAY)
				.endDate(TODAY.plusDays(1))
				.showTimeGuidance("토요일 ~ 일요일(15:00), 화요일(19:30), HOL(15:00)")
				.theatre(theatre)
				.build());
		performances.add(performance);
		wish(user, performance);
		wish(user, performance("PF-NO-GUIDANCE", TODAY, TODAY.plusDays(1), false));

		mockMvc.perform(asUser(get("/api/wishlists/calendar").param("month", "2026-09"), user))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].name").value("PF-NO-GUIDANCE"))
				.andExpect(jsonPath("$[0].showDays").value(nullValue()))
				.andExpect(jsonPath("$[0].showsOnHolidays").value(false))
				.andExpect(jsonPath("$[1].showDays").value(contains("TUESDAY", "SATURDAY", "SUNDAY")))
				.andExpect(jsonPath("$[1].showsOnHolidays").value(true));
	}

	/**
	 * 찜 여부 필드의 실제 JSON 키를 못 박는다. record의 boolean 컴포넌트 isWished가 Jackson의
	 * is-getter 규칙에 걸려 "wished"로 나가면 공연 상세(isWished)와 키가 어긋나므로, 여기서 깨지게 둔다.
	 */
	@Test
	void 찜_여부_필드의_JSON_키는_isWished다() throws Exception {
		Performance performance = performance("PF-KEY", TODAY, TODAY.plusDays(1), false);
		Wishlist wishlist = wish(user, performance);
		// 시계 빈은 한 컨텍스트를 공유하므로 절대 시각을 못 박지 않고, 저장된 값에 KST 오프셋이 붙는지만 본다.
		String expectedWishedAt = wishlist.getCreatedAt().atZone(PerformanceStatus.ZONE)
				.format(DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ssXXX"));

		mockMvc.perform(asUser(get("/api/wishlists"), user))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[0].isWished").value(true))
				.andExpect(jsonPath("$.content[0].wished").doesNotExist())
				.andExpect(jsonPath("$.content[0].status").value("ONGOING"))
				.andExpect(jsonPath("$.content[0].startDate").value(TODAY.toString()))
				.andExpect(jsonPath("$.content[0].wishedAt").value(expectedWishedAt))
				.andExpect(jsonPath("$.page").value(0))
				.andExpect(jsonPath("$.size").value(20))
				.andExpect(jsonPath("$.hasNext").value(false));

		mockMvc.perform(asUser(get("/api/performances/{id}", performance.getId()), user))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.isWished").value(true))
				.andExpect(jsonPath("$.wished").doesNotExist());

		mockMvc.perform(asUser(get("/api/wishlists/calendar").param("month", "2026-09"), user))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].isWished").value(true))
				.andExpect(jsonPath("$[0].theatreName").value("찜API극장"))
				.andExpect(jsonPath("$[0].genre").value("연극"));
	}

	@Test
	void 잘못된_page_size_month는_RFC_9457_형식의_400이다() throws Exception {
		mockMvc.perform(asUser(get("/api/wishlists").param("size", "51"), user))
				.andExpect(status().isBadRequest())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.type").value("https://showmoa.app/errors/invalid-page-size"))
				.andExpect(jsonPath("$.detail").value("size는 1 이상 50 이하여야 합니다."));

		mockMvc.perform(asUser(get("/api/wishlists").param("page", "-1"), user))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.type").value("https://showmoa.app/errors/invalid-page"));

		mockMvc.perform(asUser(get("/api/wishlists/calendar").param("month", "2026-9"), user))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.type").value("https://showmoa.app/errors/invalid-month-format"));

		mockMvc.perform(asUser(get("/api/wishlists/calendar"), user))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.type").value("https://showmoa.app/errors/missing-parameter"));
	}

	/** JwtAuthenticationFilter가 세팅하는 것과 같은 인증(principal = userId)을 붙인다. */
	private MockHttpServletRequestBuilder asUser(MockHttpServletRequestBuilder request, User owner) {
		return request.with(SecurityMockMvcRequestPostProcessors.authentication(
				new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
						owner.getId(), null, List.of(new SimpleGrantedAuthority("ROLE_USER")))));
	}

	private Performance performance(String name, LocalDate startDate, LocalDate endDate, boolean openRun) {
		Performance performance = performanceRepository.save(Performance.builder()
				.kopisId("PF-API-" + name)
				.name(name)
				.genre("연극")
				.posterUrl("https://poster.example/" + name + ".jpg")
				.startDate(startDate)
				.endDate(endDate)
				.openRun(openRun)
				.theatre(theatre)
				.build());
		performances.add(performance);
		return performance;
	}

	/** 저장할 때마다 시계를 1분 앞으로 옮겨, 찜한 시각이 저장 순서대로 벌어지게 한다. */
	private Wishlist wish(User owner, Performance performance) {
		Wishlist wishlist = wishlistRepository.saveAndFlush(new Wishlist(owner, performance));
		((MutableClock) clock).advance(Duration.ofMinutes(1));
		return wishlist;
	}
}
