package com.dawnguys.findtheatre.config;

import com.dawnguys.findtheatre.notification.FcmPushSender;
import com.dawnguys.findtheatre.notification.LoggingPushSender;
import com.dawnguys.findtheatre.notification.PushSender;
import com.google.auth.oauth2.GoogleCredentials;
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

	// SDK 기본값 0은 무제한 대기라 발송이 멈추면 같은 스케줄러 스레드의 KOPIS 동기화와 정리도 막힌다.
	private static final int CONNECT_TIMEOUT_MS = 10_000;
	private static final int READ_TIMEOUT_MS = 30_000;
	private static final int WRITE_TIMEOUT_MS = 30_000;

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
				.orElseGet(() -> FirebaseApp.initializeApp(buildOptions(credentials, credentials.getProjectId())));
		String projectId = Objects.toString(app.getOptions().getProjectId(), credentials.getProjectId());
		FirebaseMessaging messaging = FirebaseMessaging.getInstance(app);
		log.info("FCM 활성 (프로젝트 ID: {})", projectId);
		return new FcmPushSender(messaging);
	}

	static FirebaseOptions buildOptions(GoogleCredentials credentials, String projectId) {
		return FirebaseOptions.builder()
				.setCredentials(credentials)
				.setProjectId(projectId)
				.setConnectTimeout(CONNECT_TIMEOUT_MS)
				.setReadTimeout(READ_TIMEOUT_MS)
				.setWriteTimeout(WRITE_TIMEOUT_MS)
				.build();
	}
}
