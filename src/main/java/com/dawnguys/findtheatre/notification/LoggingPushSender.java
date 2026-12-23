package com.dawnguys.findtheatre.notification;

import java.util.List;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public class LoggingPushSender implements PushSender {

	@Override
	public List<Result> send(Request request) {
		log.info("웹 푸시 요청 (토큰 {}개, 제목: {}, 본문: {}, 데이터: {}, 클릭 주소: {}, TTL: {}초)",
				request.tokens().size(), request.title(), request.body(), request.data(), request.clickUrl(),
				request.ttl().toSeconds());
		return request.tokens().stream().map(Result::success).toList();
	}
}
