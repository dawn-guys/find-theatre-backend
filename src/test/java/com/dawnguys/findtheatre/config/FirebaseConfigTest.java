package com.dawnguys.findtheatre.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseOptions;
import org.junit.jupiter.api.Test;

class FirebaseConfigTest {

	@Test
	void S19_1_Firebase_옵션에_연결과_읽기와_쓰기_시간_제한을_설정한다() {
		GoogleCredentials credentials = mock(GoogleCredentials.class);
		when(credentials.createScoped(anyCollection())).thenReturn(credentials);

		FirebaseOptions options = FirebaseConfig.buildOptions(credentials, "test-project");

		assertThat(options.getConnectTimeout()).isEqualTo(10_000);
		assertThat(options.getReadTimeout()).isEqualTo(30_000);
		assertThat(options.getWriteTimeout()).isEqualTo(30_000);
	}
}
