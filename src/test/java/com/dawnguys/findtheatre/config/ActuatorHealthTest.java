package com.dawnguys.findtheatre.config;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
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
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * 서버 상태 확인 경로(/actuator/health)는 비로그인으로 볼 수 있고 UP/DOWN만 보여야 한다.
 * 외부 감시와 배포 판정이 이 경로를 쓴다. 지표(/actuator/prometheus)는 서버 안의 수집 프로그램이 읽는다.
 * 다른 Actuator 경로는 공개하지 않는다.
 */
@SpringBootTest
@ActiveProfiles({"local", "test"})
class ActuatorHealthTest {

	@Autowired
	private WebApplicationContext context;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		mockMvc = MockMvcBuilders.webAppContextSetup(context)
				.apply(SecurityMockMvcConfigurers.springSecurity())
				.build();
	}

	@Test
	void 상태_확인은_비로그인으로_UP만_보인다() throws Exception {
		mockMvc.perform(get("/actuator/health"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("UP"))
				// DB·Valkey 등 구성 요소별 상태와 세부 정보는 외부에 보이지 않는다.
				.andExpect(jsonPath("$.components").doesNotExist())
				.andExpect(jsonPath("$.details").doesNotExist())
				.andExpect(jsonPath("$.groups").doesNotExist());
	}

	@Test
	void 상태_확인은_HEAD_요청도_비로그인으로_허용한다() throws Exception {
		// 외부 감시(UptimeRobot)의 기본 요청 방식. 본문 없이 응답 코드로 정상·장애를 판정한다.
		mockMvc.perform(head("/actuator/health"))
				.andExpect(status().isOk());
	}

	@Test
	void 지표는_HEAD_요청을_비로그인으로_허용하지_않는다() throws Exception {
		mockMvc.perform(head("/actuator/prometheus"))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void 지표는_수집_프로그램이_비로그인으로_읽는다() throws Exception {
		// 서버에서는 Caddy가 외부 접근을 막고, 서버 안의 수집 프로그램만 앱에 직접 요청한다.
		mockMvc.perform(get("/actuator/prometheus"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("jvm_memory_used_bytes")))
				.andExpect(content().string(containsString("hikaricp_connections_active")));
	}

	@Test
	void 다른_Actuator_경로는_비로그인이면_거부된다() throws Exception {
		mockMvc.perform(get("/actuator/env"))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void 다른_Actuator_경로는_로그인해도_공개되지_않는다() throws Exception {
		var authentication = new UsernamePasswordAuthenticationToken(
				1L, null, List.of(new SimpleGrantedAuthority("ROLE_USER")));

		for (String path : List.of("/actuator", "/actuator/env", "/actuator/info", "/actuator/beans")) {
			mockMvc.perform(get(path).with(SecurityMockMvcRequestPostProcessors.authentication(authentication)))
					.andExpect(status().isNotFound());
		}
	}
}
