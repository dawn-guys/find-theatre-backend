package com.dawnguys.findtheatre.config;

import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class SwaggerGroupConfig {

	@Bean
	public GroupedOpenApi allGroup() {
		return GroupedOpenApi.builder()
				.group("00. 전체")
				.pathsToMatch("/api/**")
				.build();
	}

	@Bean
	public GroupedOpenApi authUserGroup() {
		return GroupedOpenApi.builder()
				.group("01. 인증·회원")
				.pathsToMatch("/api/auth/**", "/api/email/**", "/api/users/**")
				.build();
	}

	@Bean
	public GroupedOpenApi performanceGroup() {
		return GroupedOpenApi.builder()
				.group("02. 공연")
				.pathsToMatch("/api/performances/**")
				.build();
	}

	@Bean
	public GroupedOpenApi theatreGroup() {
		return GroupedOpenApi.builder()
				.group("03. 극장·지도")
				.pathsToMatch("/api/theatres/**")
				.build();
	}

	@Bean
	public GroupedOpenApi wishlistGroup() {
		return GroupedOpenApi.builder()
				.group("04. 찜")
				// 찜 추가·취소는 공연의 하위 자원이라 /api/performances 아래에 있다.
				.pathsToMatch("/api/wishlists", "/api/wishlists/**", "/api/performances/*/wishlist")
				.build();
	}

	@Bean
	public GroupedOpenApi holidayGroup() {
		return GroupedOpenApi.builder()
				.group("05. 공휴일")
				.pathsToMatch("/api/holidays")
				.build();
	}

}
