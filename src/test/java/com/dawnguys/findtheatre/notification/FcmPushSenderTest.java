package com.dawnguys.findtheatre.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.google.api.client.json.gson.GsonFactory;
import com.google.firebase.ErrorCode;
import com.google.firebase.IncomingHttpResponse;
import com.google.firebase.messaging.BatchResponse;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.MessagingErrorCode;
import com.google.firebase.messaging.MulticastMessage;
import com.google.firebase.messaging.SendResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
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

	@ParameterizedTest
	@CsvSource(value = {"UNAVAILABLE, UNAVAILABLE, 503", "NULL, PERMISSION_DENIED, 403",
			"NULL, DEADLINE_EXCEEDED, NULL"}, nullValues = "NULL")
	void S19_2_모든_응답이_서비스_장애면_안전한_정보만_담은_예외를_던진다(
			MessagingErrorCode messagingCode, ErrorCode baseCode, Integer status) throws FirebaseMessagingException {
		SendResponse failure = failedResponse(messagingCode, baseCode, status);
		FcmPushSender sender = senderWith(failure, failure);

		assertThatThrownBy(() -> sender.send(request("tok-1", "tok-2")))
				.isInstanceOf(PushSendException.class)
				.hasMessageContaining("MessagingErrorCode: " + messagingCode)
				.hasMessageContaining("ErrorCode: " + baseCode)
				.hasMessageContaining("HTTP 상태: " + (status == null ? "없음" : status))
				.hasMessageNotContaining("원본 응답 tok-1")
				.hasNoCause();
	}

	@Test
	void S19_2_토큰_오류와_서비스_실패가_섞이면_토큰별_결과를_반환한다() throws FirebaseMessagingException {
		FcmPushSender sender = senderWith(
				failedResponse(MessagingErrorCode.UNREGISTERED, ErrorCode.NOT_FOUND, 404),
				failedResponse(MessagingErrorCode.UNAVAILABLE, ErrorCode.UNAVAILABLE, 503),
				failedResponse(null, ErrorCode.PERMISSION_DENIED, 403));

		assertThat(sender.send(request("tok-1", "tok-2", "tok-3"))).containsExactly(
				new PushSender.Result("tok-1", "UNREGISTERED"),
				new PushSender.Result("tok-2", "UNAVAILABLE"),
				new PushSender.Result("tok-3", "PERMISSION_DENIED"));
	}

	@ParameterizedTest
	@EnumSource(value = MessagingErrorCode.class, names = {"INVALID_ARGUMENT", "SENDER_ID_MISMATCH"})
	void S19_2_모든_응답이_토큰_오류여도_결과를_반환한다(MessagingErrorCode code) throws FirebaseMessagingException {
		FcmPushSender sender = senderWith(failedResponse(code, ErrorCode.INVALID_ARGUMENT, 400));

		assertThat(sender.send(request("tok-1"))).containsExactly(new PushSender.Result("tok-1", code.name()));
	}

	@Test
	void S19_2_성공_응답이_섞이면_서비스_실패도_결과에_남긴다() throws FirebaseMessagingException {
		SendResponse success = mock(SendResponse.class);
		when(success.isSuccessful()).thenReturn(true);
		FcmPushSender sender = senderWith(success, failedResponse(null, ErrorCode.PERMISSION_DENIED, 403));

		assertThat(sender.send(request("tok-1", "tok-2"))).containsExactly(
				PushSender.Result.success("tok-1"), new PushSender.Result("tok-2", "PERMISSION_DENIED"));
	}

	private FcmPushSender senderWith(SendResponse... responses) throws FirebaseMessagingException {
		FirebaseMessaging messaging = mock(FirebaseMessaging.class);
		BatchResponse batch = batchWith(responses);
		when(messaging.sendEachForMulticast(any(MulticastMessage.class))).thenReturn(batch);
		return new FcmPushSender(messaging);
	}

	static BatchResponse batchWith(SendResponse... responses) {
		BatchResponse batch = mock(BatchResponse.class);
		when(batch.getResponses()).thenReturn(List.of(responses));
		return batch;
	}

	static SendResponse failedResponse(MessagingErrorCode code, ErrorCode baseCode, Integer status) {
		FirebaseMessagingException failure = mock(FirebaseMessagingException.class);
		when(failure.getMessage()).thenReturn("원본 응답 tok-1");
		when(failure.getMessagingErrorCode()).thenReturn(code);
		when(failure.getErrorCode()).thenReturn(baseCode);
		if (status != null) {
			IncomingHttpResponse http = mock(IncomingHttpResponse.class);
			when(http.getStatusCode()).thenReturn(status);
			when(failure.getHttpResponse()).thenReturn(http);
		}
		SendResponse response = mock(SendResponse.class);
		when(response.getException()).thenReturn(failure);
		return response;
	}

	private PushSender.Request request(String... tokens) {
		return new PushSender.Request(List.of(tokens), "공연", "알림 문구", Map.of(),
				"https://example.com/detail/1", Duration.ofMinutes(1));
	}
}
