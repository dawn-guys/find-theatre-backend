package com.dawnguys.findtheatre.common.exception;

import java.util.Map;
import lombok.Getter;

@Getter
public class BusinessException extends RuntimeException {

	private final ErrorCode errorCode;
	private final Map<String, Object> extensions;

	public BusinessException(ErrorCode errorCode) {
		this(errorCode, Map.of());
	}

	// ProblemDetail에 추가로 실어 보낼 구조화된 데이터가 있을 때 사용한다.
	// 예: 남은 시도 횟수, 잠금 해제까지 남은 시간 등 - 고정 메시지 문자열에
	// 동적 값을 끼워 넣지 않고, 프론트가 파싱 없이 바로 쓸 수 있게 분리한다.
	public BusinessException(ErrorCode errorCode, Map<String, Object> extensions) {
		super(errorCode.getMessage());
		this.errorCode = errorCode;
		this.extensions = extensions;
	}
}