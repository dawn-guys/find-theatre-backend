package com.dawnguys.findtheatre.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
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
import jakarta.persistence.EntityManager;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest(properties = "spring.main.allow-bean-definition-overriding=true")
@ActiveProfiles({"local", "test"})
@Transactional
class NotificationControllerTest {

	private static final String INBOX = "/api/notifications";
	private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 20, 10, 0);
	private static final String START_MESSAGE = "공연이 내일 시작해요.";
	private static final String END_MESSAGE = "공연이 12월 23일에 끝나요.";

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
	private NotificationRepository notificationRepository;

	@Autowired
	private PerformanceRepository performanceRepository;

	@Autowired
	private TheatreRepository theatreRepository;

	@Autowired
	private UserRepository userRepository;

	private MockMvc mockMvc;
	private Theatre theatre;
	private User user;
	private User otherUser;

	@BeforeEach
	void setUp() {
		moveClockTo(NOW);
		mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		theatre = theatreRepository.save(Theatre.builder().kopisId("FC-NOTIFICATION").name("알림 테스트 극장").build());
		user = userRepository.save(new User("notification-owner@example.com", "encoded"));
		otherUser = userRepository.save(new User("notification-other@example.com", "encoded"));
	}

	@Test
	void S1_내_알림만_최신순으로_모든_필드와_함께_조회한다() throws Exception {
		moveClockTo(NOW.minusDays(1));
		Notification newest = startNotification(user, "공연 1");
		moveClockTo(NOW.minusDays(3));
		Notification oldest = startNotification(user, "공연 3");
		moveClockTo(NOW.minusDays(2));
		Notification middle = notification(user, "공연 2", NotificationType.END_REMINDER, END_MESSAGE);
		middle.markRead();
		moveClockTo(NOW);
		startNotification(otherUser, "다른 사용자의 공연");
		entityManager.flush();
		entityManager.clear();

		mockMvc.perform(asUser(get(INBOX), user))
				.andExpect(status().isOk())
				.andExpect(content().json("[" + json(newest, NOW.minusDays(1)) + ","
						+ json(middle, NOW.minusDays(2)) + "," + json(oldest, NOW.minusDays(3)) + "]",
						JsonCompareMode.STRICT));
	}

	@Test
	void S2_내_안_읽은_알림의_개수를_조회한다() throws Exception {
		startNotification(user, "공연 1").markRead();
		startNotification(user, "공연 2");
		startNotification(user, "공연 3");
		startNotification(otherUser, "다른 사용자의 공연");

		expectUnreadCount(user, 2);
	}

	@Test
	void 목록의_생성_시각은_한국_표준시_오프셋을_포함한다() throws Exception {
		startNotification(user, "공연");

		mockMvc.perform(asUser(get(INBOX), user))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].createdAt").value("2026-12-20T10:00:00+09:00"));
	}

	@Test
	void 안_읽은_개수는_90일_경계를_포함하고_더_오래된_알림은_제외한다() throws Exception {
		moveClockTo(NOW.minusDays(90).minusSeconds(1));
		startNotification(user, "기간 밖 공연");
		moveClockTo(NOW.minusDays(90));
		startNotification(user, "경계 공연");
		moveClockTo(NOW);
		startNotification(user, "최근 공연");

		expectUnreadCount(user, 2);
	}

	@Test
	void S3_토큰_없이_목록을_조회하면_401을_반환한다() throws Exception {
		mockMvc.perform(get(INBOX))
				.andExpect(status().isUnauthorized())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.type").value("https://showmoa.app/errors/unauthorized"));
	}

	@Test
	void S4_알림_하나를_읽으면_204를_반환하고_안_읽은_개수가_하나_줄어든다() throws Exception {
		Notification notification = startNotification(user, "공연");
		expectUnreadCount(user, 1);

		mockMvc.perform(asUser(patch(INBOX + "/{id}/read", notification.getId()), user))
				.andExpect(status().isNoContent());

		mockMvc.perform(asUser(get(INBOX), user))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].id").value(notification.getId()))
				.andExpect(jsonPath("$[0].read").value(true));
		expectUnreadCount(user, 0);
	}

	@Test
	void S5_남의_알림을_읽으려_하면_404를_반환하고_읽음_상태를_유지한다() throws Exception {
		Notification notification = startNotification(otherUser, "다른 사용자의 공연");

		mockMvc.perform(asUser(patch(INBOX + "/{id}/read", notification.getId()), user))
				.andExpect(status().isNotFound())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.type").value("https://showmoa.app/errors/notification-not-found"));

		mockMvc.perform(asUser(get(INBOX), otherUser))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].id").value(notification.getId()))
				.andExpect(jsonPath("$[0].read").value(false));
	}

	@Test
	void S6_전체_읽음은_내_알림에만_적용된다() throws Exception {
		startNotification(user, "공연 1");
		startNotification(user, "공연 2");
		startNotification(user, "공연 3");
		startNotification(otherUser, "다른 사용자의 공연");

		mockMvc.perform(asUser(patch(INBOX + "/read-all"), user))
				.andExpect(status().isNoContent());

		expectUnreadCount(user, 0);
		expectUnreadCount(otherUser, 1);
	}

	@Test
	void S24_사용자를_삭제하면_그_사용자의_알림만_삭제된다() {
		List<Long> deletedIds = List.of(startNotification(user, "공연 1").getId(),
				startNotification(user, "공연 2").getId());
		List<Long> survivingIds = List.of(startNotification(otherUser, "다른 공연 1").getId(),
				startNotification(otherUser, "다른 공연 2").getId());

		userRepository.delete(user);
		userRepository.flush();
		entityManager.clear();

		assertThat(notificationRepository.findAllById(deletedIds)).isEmpty();
		assertThat(notificationRepository.findAllById(survivingIds))
				.allSatisfy(notification -> assertThat(notification.isRead()).isFalse())
				.extracting(Notification::getId).containsExactlyInAnyOrderElementsOf(survivingIds);
	}

	@Test
	void 목록은_90일_경계를_포함하고_최신_200개까지_반환한다() throws Exception {
		moveClockTo(NOW.minusDays(90).minusSeconds(1));
		startNotification(user, "기간 밖 공연");
		moveClockTo(NOW.minusDays(90));
		Notification boundary = startNotification(user, "경계 공연");
		moveClockTo(NOW);

		mockMvc.perform(asUser(get(INBOX), user))
				.andExpect(status().isOk())
				.andExpect(content().json("[" + json(boundary, NOW.minusDays(90)) + "]", JsonCompareMode.STRICT));

		startNotification(user, "가장 오래된 공연");
		Notification oldestVisible = startNotification(user, "목록 마지막 공연");
		for (int i = 0; i < 198; i++) {
			startNotification(user, "공연 " + i);
		}
		Notification newest = startNotification(user, "최신 공연");

		mockMvc.perform(asUser(get(INBOX), user))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(200))
				.andExpect(jsonPath("$[0].id").value(newest.getId()))
				.andExpect(jsonPath("$[199].id").value(oldestVisible.getId()));
	}

	@Test
	void 같은_사용자와_공연과_종류의_알림도_대상_날짜가_다르면_함께_저장된다() {
		Performance performance = performance("일정이 바뀐 공연");
		LocalDate firstDate = NOW.toLocalDate().plusDays(1);
		LocalDate secondDate = firstDate.plusWeeks(1);
		Notification first = notificationRepository.save(
				new Notification(user, performance, NotificationType.START_REMINDER, firstDate, START_MESSAGE));
		Notification second = notificationRepository.save(
				new Notification(user, performance, NotificationType.START_REMINDER, secondDate, START_MESSAGE));
		notificationRepository.flush();
		entityManager.clear();

		assertThat(notificationRepository.findAllById(List.of(first.getId(), second.getId())))
				.extracting(Notification::getTargetDate)
				.containsExactlyInAnyOrder(firstDate, secondDate);
	}

	private void moveClockTo(LocalDateTime dateTime) {
		clock.advance(Duration.between(clock.instant(), dateTime.atZone(clock.getZone()).toInstant()));
	}

	private Notification startNotification(User owner, String name) {
		return notification(owner, name, NotificationType.START_REMINDER, START_MESSAGE);
	}

	private Notification notification(User owner, String name, NotificationType type, String message) {
		LocalDate targetDate = LocalDate.now(clock).plusDays(type == NotificationType.START_REMINDER ? 1 : 3);
		return notificationRepository.save(new Notification(owner, performance(name), type, targetDate, message));
	}

	private Performance performance(String name) {
		return performanceRepository.save(Performance.builder()
				.kopisId("PF-NOTIFICATION-" + name)
				.name(name)
				.theatre(theatre)
				.build());
	}

	private void expectUnreadCount(User owner, long count) throws Exception {
		mockMvc.perform(asUser(get(INBOX + "/unread-count"), owner))
				.andExpect(status().isOk())
				.andExpect(content().json("{\"count\":" + count + "}", JsonCompareMode.STRICT));
	}

	private MockHttpServletRequestBuilder asUser(MockHttpServletRequestBuilder request, User owner) {
		return request.with(SecurityMockMvcRequestPostProcessors.authentication(
				UsernamePasswordAuthenticationToken.authenticated(
						owner.getId(), null, List.of(new SimpleGrantedAuthority("ROLE_USER")))));
	}

	private String json(Notification notification, LocalDateTime createdAt) {
		return """
				{"id":%d,"type":"%s","performanceId":%d,"performanceName":"%s","message":"%s","read":%b,"createdAt":"%s"}
				""".formatted(notification.getId(), notification.getType(), notification.getPerformance().getId(),
				notification.getPerformanceName(), notification.getMessage(), notification.isRead(),
				createdAt.atZone(PerformanceStatus.ZONE).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME));
	}
}
