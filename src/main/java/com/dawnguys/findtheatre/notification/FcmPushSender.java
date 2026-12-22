package com.dawnguys.findtheatre.notification;

import com.google.firebase.IncomingHttpResponse;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.MessagingErrorCode;
import com.google.firebase.messaging.MulticastMessage;
import com.google.firebase.messaging.SendResponse;
import com.google.firebase.messaging.WebpushConfig;
import com.google.firebase.messaging.WebpushFcmOptions;
import com.google.firebase.messaging.WebpushNotification;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class FcmPushSender implements PushSender {

	private static final int MAX_TOKENS_PER_REQUEST = 500;
	private static final EnumSet<MessagingErrorCode> TOKEN_ERRORS = EnumSet.of(
			MessagingErrorCode.UNREGISTERED, MessagingErrorCode.INVALID_ARGUMENT, MessagingErrorCode.SENDER_ID_MISMATCH);

	private final FirebaseMessaging messaging;

	@Override
	public List<Result> send(Request request) {
		WebpushConfig webpush = webpushConfig(request);
		List<Result> results = new ArrayList<>(request.tokens().size());
		FirebaseMessagingException firstServiceFailure = null;
		boolean hasSuccessOrTokenError = false;
		for (int start = 0; start < request.tokens().size(); start += MAX_TOKENS_PER_REQUEST) {
			int end = Math.min(start + MAX_TOKENS_PER_REQUEST, request.tokens().size());
			List<String> tokens = request.tokens().subList(start, end);
			MulticastMessage message = MulticastMessage.builder()
					.addAllTokens(tokens)
					.putAllData(request.data())
					.setWebpushConfig(webpush)
					.build();
			List<SendResponse> responses = sendMulticast(message);
			for (int index = 0; index < responses.size(); index++) {
				String token = tokens.get(index);
				SendResponse response = responses.get(index);
				if (response.isSuccessful()) {
					hasSuccessOrTokenError = true;
					results.add(Result.success(token));
				} else {
					FirebaseMessagingException failure = response.getException();
					if (TOKEN_ERRORS.contains(failure.getMessagingErrorCode())) {
						hasSuccessOrTokenError = true;
					} else if (firstServiceFailure == null) {
						firstServiceFailure = failure;
					}
					results.add(toResult(token, failure));
				}
			}
		}
		// SDK가 장애도 토큰별 응답으로 돌려주므로 요청 전체가 장애 응답인 경우를 예외로 바꾼다.
		if (!hasSuccessOrTokenError && firstServiceFailure != null) {
			throw toPushSendException(firstServiceFailure);
		}
		return results;
	}

	static WebpushConfig webpushConfig(Request request) {
		return WebpushConfig.builder()
				.setNotification(WebpushNotification.builder().setTitle(request.title()).setBody(request.body()).build())
				.setFcmOptions(WebpushFcmOptions.withLink(request.clickUrl()))
				.putHeader("TTL", Long.toString(request.ttl().toSeconds()))
				.build();
	}

	private List<SendResponse> sendMulticast(MulticastMessage message) {
		try {
			return messaging.sendEachForMulticast(message).getResponses();
		} catch (FirebaseMessagingException exception) {
			throw toPushSendException(exception);
		}
	}

	private PushSendException toPushSendException(FirebaseMessagingException exception) {
		IncomingHttpResponse response = exception.getHttpResponse();
		String httpStatus = response == null ? "없음" : Integer.toString(response.getStatusCode());
		// 원본 예외 메시지에 요청 정보가 들어갈 수 있어 코드와 상태만 전달한다.
		return new PushSendException("FCM 멀티캐스트 요청 실패 (MessagingErrorCode: %s, ErrorCode: %s, HTTP 상태: %s)"
				.formatted(exception.getMessagingErrorCode(), exception.getErrorCode(), httpStatus));
	}

	private Result toResult(String token, FirebaseMessagingException failure) {
		MessagingErrorCode errorCode = failure.getMessagingErrorCode();
		return new Result(token, errorCode == null ? failure.getErrorCode().name() : errorCode.name());
	}
}
