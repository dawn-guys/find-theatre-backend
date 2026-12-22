package com.dawnguys.findtheatre.notification;

import com.google.api.client.json.gson.GsonFactory;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.JsonPathExpectationsHelper;

class FcmPushSenderTest {

	@ParameterizedTest
	@ValueSource(longs = {50_400, 309_600})
	void S17_1_웹_푸시_헤더에_TTL을_초_문자열로_넣는다(long ttlSeconds) throws IOException {
		PushSender.Request request = new PushSender.Request(List.of("tok-1"), "공연", "알림 문구",
				Map.of(), "https://example.com/detail/1", Duration.ofSeconds(ttlSeconds));

		String payload = GsonFactory.getDefaultInstance().toString(FcmPushSender.webpushConfig(request));

		new JsonPathExpectationsHelper("$.headers.TTL").assertValue(payload, Long.toString(ttlSeconds));
	}
}
