package com.dawnguys.findtheatre.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dawnguys.findtheatre.user.User;
import com.dawnguys.findtheatre.user.UserRepository;
import jakarta.persistence.EntityManager;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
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

@SpringBootTest
@ActiveProfiles({"local", "test"})
@Transactional
class NotificationSettingControllerTest {

	private static final String PATH = "/api/notification-settings";
	private static final String DEFAULT_SETTINGS = "{\"startReminder\":true,\"endReminder\":true}";
	private static final String START_DISABLED = "{\"startReminder\":false,\"endReminder\":true}";
	private static final String END_DISABLED = "{\"startReminder\":true,\"endReminder\":false}";

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private EntityManager entityManager;

	@Autowired
	private NotificationSettingRepository notificationSettingRepository;

	@Autowired
	private UserRepository userRepository;

	private MockMvc mockMvc;
	private User user;
	private User otherUser;

	@BeforeEach
	void setUp() {
		mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		user = userRepository.save(new User("notification-setting-owner@example.com", "encoded"));
		otherUser = userRepository.save(new User("notification-setting-other@example.com", "encoded"));
	}

	@Test
	void S7_설정이_없으면_두_알림이_모두_켜져_있다() throws Exception {
		assertThat(notificationSettingRepository.findByUserId(user.getId())).isEmpty();

		expectSettings(user, DEFAULT_SETTINGS);

		assertThat(notificationSettingRepository.findByUserId(user.getId())).isEmpty();
	}

	@Test
	void S8_설정을_처음_저장하거나_변경하면_204를_반환하고_재조회에_반영한다() throws Exception {
		updateSettings(user, START_DISABLED);
		expectSettings(user, START_DISABLED);
		Long settingId = notificationSettingRepository.findByUserId(user.getId()).orElseThrow().getId();

		updateSettings(user, END_DISABLED);
		expectSettings(user, END_DISABLED);

		assertThat(notificationSettingRepository.findByUserId(user.getId()))
				.hasValueSatisfying(setting -> assertThat(setting.getId()).isEqualTo(settingId));
	}

	@Test
	void S24_2_사용자를_삭제하면_그_사용자의_설정만_삭제된다() throws Exception {
		updateSettings(user, START_DISABLED);
		updateSettings(otherUser, END_DISABLED);
		Long otherSettingId = notificationSettingRepository.findByUserId(otherUser.getId()).orElseThrow().getId();

		userRepository.delete(user);
		userRepository.flush();
		entityManager.clear();

		assertThat(notificationSettingRepository.findByUserId(user.getId())).isEmpty();
		assertThat(notificationSettingRepository.findByUserId(otherUser.getId())).hasValueSatisfying(setting -> {
			assertThat(setting.getId()).isEqualTo(otherSettingId);
			assertThat(setting.isStartReminder()).isTrue();
			assertThat(setting.isEndReminder()).isFalse();
		});
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"{\"startReminder\":null,\"endReminder\":true}",
			"{\"startReminder\":true,\"endReminder\":null}",
			"{\"endReminder\":true}",
			"{\"startReminder\":true}"
	})
	void PUT_필수_값이_null이거나_빠지면_400을_반환한다(String body) throws Exception {
		mockMvc.perform(asUser(put(PATH).contentType(MediaType.APPLICATION_JSON).content(body), user))
				.andExpect(status().isBadRequest())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.type").value("https://showmoa.app/errors/validation-failed"));

		assertThat(notificationSettingRepository.findByUserId(user.getId())).isEmpty();
	}

	@Test
	void 미인증_사용자가_설정을_조회하면_401을_반환한다() throws Exception {
		mockMvc.perform(get(PATH))
				.andExpect(status().isUnauthorized())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.type").value("https://showmoa.app/errors/unauthorized"));
	}

	private void expectSettings(User owner, String expected) throws Exception {
		mockMvc.perform(asUser(get(PATH), owner))
				.andExpect(status().isOk())
				.andExpect(content().json(expected, JsonCompareMode.STRICT));
	}

	private void updateSettings(User owner, String body) throws Exception {
		mockMvc.perform(asUser(put(PATH).contentType(MediaType.APPLICATION_JSON).content(body), owner))
				.andExpect(status().isNoContent());
	}

	private MockHttpServletRequestBuilder asUser(MockHttpServletRequestBuilder request, User owner) {
		return request.with(SecurityMockMvcRequestPostProcessors.authentication(
				UsernamePasswordAuthenticationToken.authenticated(
						owner.getId(), null, List.of(new SimpleGrantedAuthority("ROLE_USER")))));
	}
}
