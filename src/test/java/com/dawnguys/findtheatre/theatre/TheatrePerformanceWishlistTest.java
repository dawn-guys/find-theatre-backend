package com.dawnguys.findtheatre.theatre;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dawnguys.findtheatre.performance.Performance;
import com.dawnguys.findtheatre.performance.PerformanceRepository;
import com.dawnguys.findtheatre.user.User;
import com.dawnguys.findtheatre.user.UserRepository;
import com.dawnguys.findtheatre.wishlist.Wishlist;
import com.dawnguys.findtheatre.wishlist.WishlistRepository;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * 극장별 공연 목록(지도 바텀시트)의 isWished가 공연 상세와 같은 찜 내역을 보는지 확인한다.
 * 비로그인도 조회할 수 있는 API지만, 토큰을 보내면 찜 여부가 채워져야 한다.
 *
 * <p>응답 배열의 순서는 쿼리에 맡겨져 있어 보장되지 않으므로, 극장마다 공연을 하나만 두고
 * $[0]으로 단정한다.
 */
@SpringBootTest
@ActiveProfiles({"local", "test"})
class TheatrePerformanceWishlistTest {

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private TheatreRepository theatreRepository;

	@Autowired
	private PerformanceRepository performanceRepository;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private WishlistRepository wishlistRepository;

	private MockMvc mockMvc;
	private Theatre wishedTheatre;
	private Theatre otherTheatre;
	private User user;
	private User otherUser;
	private final List<Performance> performances = new ArrayList<>();
	private final List<Wishlist> wishlists = new ArrayList<>();

	@BeforeEach
	void setUp() {
		mockMvc = MockMvcBuilders.webAppContextSetup(context)
				.apply(SecurityMockMvcConfigurers.springSecurity())
				.build();
		wishedTheatre = theatreRepository.save(Theatre.builder().kopisId("FC-TW-1").name("찜한공연극장").build());
		otherTheatre = theatreRepository.save(Theatre.builder().kopisId("FC-TW-2").name("안찜한공연극장").build());
		user = userRepository.save(new User("theatre-wish-owner@example.com", "encoded"));
		otherUser = userRepository.save(new User("theatre-wish-other@example.com", "encoded"));

		Performance wished = savePerformance("PF-TW-WISHED", wishedTheatre);
		savePerformance("PF-TW-NOT-WISHED", otherTheatre);
		wishlists.add(wishlistRepository.saveAndFlush(new Wishlist(user, wished)));
	}

	@AfterEach
	void tearDown() {
		wishlistRepository.deleteAll(wishlists);
		performanceRepository.deleteAll(performances);
		theatreRepository.deleteAll(List.of(wishedTheatre, otherTheatre));
		userRepository.deleteAll(List.of(user, otherUser));
	}

	@Test
	void 토큰을_보내면_극장별_공연_목록에_찜_여부가_채워진다() throws Exception {
		mockMvc.perform(asUser(get("/api/theatres/{id}/performances", wishedTheatre.getId()), user))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].name").value("PF-TW-WISHED"))
				.andExpect(jsonPath("$[0].isWished").value(true))
				.andExpect(jsonPath("$[0].wished").doesNotExist());
	}

	@Test
	void 찜하지_않은_공연은_토큰을_보내도_false다() throws Exception {
		mockMvc.perform(asUser(get("/api/theatres/{id}/performances", otherTheatre.getId()), user))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].name").value("PF-TW-NOT-WISHED"))
				.andExpect(jsonPath("$[0].isWished").value(false));
	}

	@Test
	void 비로그인이면_찜_여부는_false다() throws Exception {
		mockMvc.perform(get("/api/theatres/{id}/performances", wishedTheatre.getId()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].isWished").value(false));
	}

	@Test
	void 다른_사용자의_찜은_반영되지_않는다() throws Exception {
		mockMvc.perform(asUser(get("/api/theatres/{id}/performances", wishedTheatre.getId()), otherUser))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].isWished").value(false));
	}

	private MockHttpServletRequestBuilder asUser(MockHttpServletRequestBuilder request, User owner) {
		return request.with(SecurityMockMvcRequestPostProcessors.authentication(
				new UsernamePasswordAuthenticationToken(
						owner.getId(), null, List.of(new SimpleGrantedAuthority("ROLE_USER")))));
	}

	private Performance savePerformance(String name, Theatre theatre) {
		Performance performance = performanceRepository.save(Performance.builder()
				.kopisId(name)
				.name(name)
				.genre("연극")
				.startDate(LocalDate.of(2026, 9, 1))
				.endDate(LocalDate.of(2026, 12, 31))
				.openRun(false)
				.theatre(theatre)
				.build());
		performances.add(performance);
		return performance;
	}
}
