package com.dawnguys.findtheatre.config;

import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class SwaggerGroupConfig {

	@Bean
	public GroupedOpenApi authGroup() {
		return GroupedOpenApi.builder()
				.group("01. 인증-KOPIS")
				.pathsToMatch("/api/auth/**", "/api/internal/kopis/**", "/api/email/**")
				.build();
	}

	@Bean
	public GroupedOpenApi userPerformanceGroup() {
		return GroupedOpenApi.builder()
				.group("02. User-Performance")
				.pathsToMatch("/api/users/**", "/api/performances/**")
				.build();
	}

	@Bean
	public GroupedOpenApi wishlistCalendarGroup() {
		return GroupedOpenApi.builder()
				.group("03. Wishlist-캘린더")
				.pathsToMatch("/api/wishlists/**", "/api/calendar/**")
				.build();
	}

	@Bean
	public GroupedOpenApi theatreGroup() {
		return GroupedOpenApi.builder()
				.group("04. Theatre-지도")
				.pathsToMatch("/api/theatres/**")
				.build();
	}

}