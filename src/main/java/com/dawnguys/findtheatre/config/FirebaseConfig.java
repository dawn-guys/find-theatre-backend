package com.dawnguys.findtheatre.config;

import com.dawnguys.findtheatre.notification.FcmPushSender;
import com.dawnguys.findtheatre.notification.LoggingPushSender;
import com.dawnguys.findtheatre.notification.PushSender;
import com.google.auth.oauth2.ServiceAccountCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.FirebaseMessaging;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Slf4j
@Configuration(proxyBeanMethods = false)
public class FirebaseConfig {

	@Bean
	PushSender pushSender(@Value("${app.firebase.credentials-path}") String credentialsPath) throws IOException {
		if (credentialsPath.isBlank()) {
			log.info("FCM 비활성(로그 발송기)");
			return new LoggingPushSender();
		}

		ServiceAccountCredentials credentials;
		try (InputStream stream = Files.newInputStream(Path.of(credentialsPath))) {
			credentials = ServiceAccountCredentials.fromStream(stream);
		}
		FirebaseApp app = FirebaseApp.getApps().stream()
				.filter(existing -> FirebaseApp.DEFAULT_APP_NAME.equals(existing.getName()))
				.findFirst()
				.orElseGet(() -> FirebaseApp.initializeApp(FirebaseOptions.builder()
						.setCredentials(credentials)
						.setProjectId(credentials.getProjectId())
						.build()));
		String projectId = Objects.toString(app.getOptions().getProjectId(), credentials.getProjectId());
		FirebaseMessaging messaging = FirebaseMessaging.getInstance(app);
		log.info("FCM 활성 (프로젝트 ID: {})", projectId);
		return new FcmPushSender(messaging);
	}
}
