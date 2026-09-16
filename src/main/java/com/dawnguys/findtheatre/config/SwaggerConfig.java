package com.dawnguys.findtheatre.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class SwaggerConfig {

	private static final String BEARER_AUTH = "bearerAuth";

	@Bean
	public OpenAPI openAPI() {
		return new OpenAPI()
				.info(apiInfo())
				.components(new Components().addSecuritySchemes(BEARER_AUTH, bearerAuthScheme()))
				.addSecurityItem(new SecurityRequirement().addList(BEARER_AUTH));
	}

	private Info apiInfo() {
		return new Info()
				.title("Show Moa API")
				.description("공연예술 통합 검색 서비스 - 쇼모아 백엔드 API")
				.version("v0.1");
	}

	private SecurityScheme bearerAuthScheme() {
		return new SecurityScheme()
				.type(SecurityScheme.Type.HTTP)
				.scheme("bearer")
				.bearerFormat("JWT");
	}

}
