package com.dawnguys.findtheatre.notification;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.PropertySourcesPropertyResolver;
import org.springframework.core.io.ClassPathResource;

class DeviceTokenRetentionTest {

	@Test
	void 기기_토큰_보관_기간은_application_yml의_refresh_토큰_유효_기간과_같다() throws IOException {
		MutablePropertySources sources = new MutablePropertySources();
		new YamlPropertySourceLoader().load("application", new ClassPathResource("application.yml"))
				.forEach(sources::addLast);
		long refreshTokenExpirationMs = new PropertySourcesPropertyResolver(sources)
				.getRequiredProperty("jwt.refresh-token-expiration", Long.class);

		assertThat(Duration.ofDays(NotificationCleanupService.TOKEN_RETENTION_DAYS))
				.isEqualTo(Duration.ofMillis(refreshTokenExpirationMs));
	}
}
