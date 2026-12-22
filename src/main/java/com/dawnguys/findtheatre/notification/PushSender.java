package com.dawnguys.findtheatre.notification;

import java.time.Duration;
import java.util.List;
import java.util.Map;

public interface PushSender {

	List<Result> send(Request request);

	record Request(List<String> tokens, String title, String body, Map<String, String> data, String clickUrl, Duration ttl) {
		public Request {
			tokens = List.copyOf(tokens);
			data = Map.copyOf(data);
		}
	}

	record Result(String token, String errorCode) {
		public static Result success(String token) {
			return new Result(token, null);
		}

		public boolean succeeded() {
			return errorCode == null;
		}
	}
}
