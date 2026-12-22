package com.dawnguys.findtheatre.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dawnguys.findtheatre.performance.PerformanceStatus;
import com.dawnguys.findtheatre.support.MutableClock;
import com.dawnguys.findtheatre.user.User;
import com.dawnguys.findtheatre.user.UserRepository;
import jakarta.persistence.EntityManager;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest(properties = "spring.main.allow-bean-definition-overriding=true")
@ActiveProfiles({"local", "test"})
@Transactional
class DeviceTokenControllerTest {

	private static final String PATH = "/api/device-tokens";
	private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 20, 10, 0);

	@TestConfiguration
	static class FixedClockConfig {

		@Bean
		MutableClock clock() {
			return new MutableClock(NOW.atZone(PerformanceStatus.ZONE).toInstant(), PerformanceStatus.ZONE);
		}
	}

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private MutableClock clock;

	@Autowired
	private EntityManager entityManager;

	@Autowired
	private DeviceTokenRepository deviceTokenRepository;

	@Autowired
	private UserRepository userRepository;

	private MockMvc mockMvc;
	private User user;
	private User otherUser;

	@BeforeEach
	void setUp() {
		moveClockTo(NOW);
		mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		user = userRepository.save(new User("device-token-owner@example.com", "encoded"));
		otherUser = userRepository.save(new User("device-token-other@example.com", "encoded"));
	}

	@Test
	void S14_같은_토큰을_두_번_등록하면_한_행의_마지막_등록_시각이_갱신된다() throws Exception {
		register(user, "tok-1");
		DeviceToken firstRegistration = tokensFor(user).getFirst();
		assertThat(firstRegistration.getLastRegisteredAt()).isEqualTo(NOW);
		LocalDateTime secondRegistration = NOW.plusMinutes(5);
		moveClockTo(secondRegistration);

		register(user, "tok-1");

		assertThat(tokensFor(user)).singleElement().satisfies(token -> {
			assertThat(token.getId()).isEqualTo(firstRegistration.getId());
			assertThat(token.getToken()).isEqualTo("tok-1");
			assertThat(token.getLastRegisteredAt()).isEqualTo(secondRegistration);
		});
	}

	@Test
	void S14_1_열한_번째_토큰을_등록하면_마지막_등록이_가장_오래된_토큰을_지운다() throws Exception {
		register(user, "tok-1");
		moveClockTo(NOW.minusMinutes(1));
		register(user, "tok-2");
		for (int i = 3; i <= 10; i++) {
			moveClockTo(NOW.plusMinutes(i));
			register(user, "tok-" + i);
		}
		moveClockTo(NOW.plusMinutes(11));

		register(user, "tok-11");

		assertThat(tokensFor(user)).hasSize(10).extracting(DeviceToken::getToken)
				.containsExactlyInAnyOrder("tok-1", "tok-3", "tok-4", "tok-5", "tok-6",
						"tok-7", "tok-8", "tok-9", "tok-10", "tok-11");
	}

	@Test
	void S15_같은_토큰을_다른_사용자가_등록하면_새_소유자의_발송_조회에만_나온다() throws Exception {
		register(user, "tok-1");
		Long tokenId = tokensFor(user).getFirst().getId();

		register(otherUser, "tok-1");

		assertThat(tokensFor(user)).isEmpty();
		assertThat(deviceTokenRepository.findByUserIdIn(List.of(user.getId(), otherUser.getId())))
				.singleElement().satisfies(token -> {
					assertThat(token.getId()).isEqualTo(tokenId);
					assertThat(token.getToken()).isEqualTo("tok-1");
					assertThat(token.getUser().getId()).isEqualTo(otherUser.getId());
				});
	}

	@Test
	void S16_본인_토큰만_삭제하고_남의_토큰과_없는_토큰도_204를_반환한다() throws Exception {
		register(user, "tok-1");
		register(otherUser, "tok-2");

		deleteToken(user, "tok-1");
		deleteToken(user, "tok-2");
		deleteToken(user, "tok-absent");

		assertThat(tokensFor(user)).isEmpty();
		assertThat(tokensFor(otherUser)).extracting(DeviceToken::getToken).containsExactly("tok-2");
	}

	@Test
	void S24_3_사용자를_삭제하면_그_사용자의_토큰만_삭제된다() throws Exception {
		register(user, "tok-1");
		register(otherUser, "tok-2");
		Long otherTokenId = tokensFor(otherUser).getFirst().getId();

		userRepository.delete(user);
		userRepository.flush();
		entityManager.clear();

		assertThat(tokensFor(user)).isEmpty();
		assertThat(tokensFor(otherUser)).singleElement().satisfies(token -> {
			assertThat(token.getId()).isEqualTo(otherTokenId);
			assertThat(token.getToken()).isEqualTo("tok-2");
			assertThat(token.getLastRegisteredAt()).isEqualTo(NOW);
		});
	}

	@ParameterizedTest
	@MethodSource("invalidTokens")
	void 잘못된_토큰의_등록과_삭제는_400을_반환한다(String token) throws Exception {
		for (MockHttpServletRequestBuilder request : List.of(put(PATH), delete(PATH))) {
			mockMvc.perform(asUser(tokenBody(request, token), user))
					.andExpect(status().isBadRequest())
					.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
					.andExpect(jsonPath("$.type").value("https://showmoa.app/errors/validation-failed"));
		}
		assertThat(tokensFor(user)).isEmpty();
	}

	private static Stream<String> invalidTokens() {
		return Stream.of("", " ", "a".repeat(2049), "한글", "tok en");
	}

	@Test
	void 보이는_ASCII_2048자는_등록할_수_있다() throws Exception {
		String token = "a".repeat(2046) + "!~";

		register(user, token);

		assertThat(tokensFor(user)).extracting(DeviceToken::getToken).containsExactly(token);
	}

	@Test
	void 미인증_사용자의_토큰_등록은_401을_반환한다() throws Exception {
		mockMvc.perform(tokenBody(put(PATH), "tok-1"))
				.andExpect(status().isUnauthorized())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.type").value("https://showmoa.app/errors/unauthorized"));
	}

	private List<DeviceToken> tokensFor(User owner) {
		return deviceTokenRepository.findByUserIdIn(List.of(owner.getId()));
	}

	private void register(User owner, String token) throws Exception {
		mockMvc.perform(asUser(tokenBody(put(PATH), token), owner)).andExpect(status().isNoContent());
	}

	private void deleteToken(User owner, String token) throws Exception {
		mockMvc.perform(asUser(tokenBody(delete(PATH), token), owner)).andExpect(status().isNoContent());
	}

	private MockHttpServletRequestBuilder tokenBody(MockHttpServletRequestBuilder request, String token) {
		return request.contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"%s\"}".formatted(token));
	}

	private MockHttpServletRequestBuilder asUser(MockHttpServletRequestBuilder request, User owner) {
		return request.with(SecurityMockMvcRequestPostProcessors.authentication(
				UsernamePasswordAuthenticationToken.authenticated(
						owner.getId(), null, List.of(new SimpleGrantedAuthority("ROLE_USER")))));
	}

	private void moveClockTo(LocalDateTime time) {
		clock.advance(Duration.between(clock.instant(), time.atZone(PerformanceStatus.ZONE).toInstant()));
	}
}
