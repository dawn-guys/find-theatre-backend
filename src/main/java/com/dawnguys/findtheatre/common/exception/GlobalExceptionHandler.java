package com.dawnguys.findtheatre.common.exception;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    // RFC 9457 "type" 필드의 기본 URI. 실제로 이 주소에 문서가 있을 필요는 없고,
    // 에러 종류를 구분하는 고유 식별자 역할만 한다.
    private static final String ERROR_TYPE_BASE_URI = "https://showmoa.app/errors/";

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ProblemDetail> handleBusinessException(BusinessException e, HttpServletRequest request) {
        log.warn("BusinessException 발생: {}", e.getErrorCode());
        ErrorCode errorCode = e.getErrorCode();
        ProblemDetail problemDetail = buildProblemDetail(
                errorCode.getStatus(), errorCode.getCode(), errorCode.getTitle(), errorCode.getMessage(), request);
        return ResponseEntity.status(errorCode.getStatus()).body(problemDetail);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ProblemDetail> handleValidationException(MethodArgumentNotValidException e,
            HttpServletRequest request) {
        String message = e.getBindingResult().getFieldErrors().stream()
                .map(FieldError::getDefaultMessage)
                .findFirst()
                .orElse("잘못된 요청입니다.");

        log.warn("Validation 실패: {}", message);
        ProblemDetail problemDetail = buildProblemDetail(
                HttpStatus.BAD_REQUEST, "validation-failed", "Validation Failed", message, request);
        return ResponseEntity.badRequest().body(problemDetail);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ProblemDetail> handleDataIntegrityViolationException(DataIntegrityViolationException e,
            HttpServletRequest request) {
        log.warn("DB 제약조건 위반: {}", e.getMessage());
        ErrorCode errorCode = ErrorCode.DATA_CONFLICT;
        ProblemDetail problemDetail = buildProblemDetail(
                errorCode.getStatus(), errorCode.getCode(), errorCode.getTitle(), errorCode.getMessage(), request);
        return ResponseEntity.status(errorCode.getStatus()).body(problemDetail);
    }

    // 위 핸들러들이 예상하지 못한, 완전히 새로운 예외에 대한 최후의 안전망.
    // 클라이언트에게는 내부 구현을 드러내지 않는 일반 메시지만 응답하고,
    // 실제 원인은 서버 로그에 남겨 추적할 수 있게 한다.
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handleUnexpectedException(Exception e, HttpServletRequest request) {
        log.error("예상치 못한 예외 발생", e);
        ProblemDetail problemDetail = buildProblemDetail(
                HttpStatus.INTERNAL_SERVER_ERROR, "internal-server-error", "Internal Server Error",
                "서버 오류가 발생했습니다. 잠시 후 다시 시도해주세요.", request);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(problemDetail);
    }

    // RFC 9457(Problem Details for HTTP APIs) 형식으로 응답 본문을 만든다.
    // type: 에러 종류를 구분하는 고유 식별자, title: 사람이 읽을 수 있는 요약,
    // detail: 이번 요청에 한정된 구체적 설명, instance: 에러가 발생한 실제 요청 경로.
    private ProblemDetail buildProblemDetail(HttpStatus status, String code, String title, String detail,
            HttpServletRequest request) {
        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(status, detail);
        problemDetail.setType(java.net.URI.create(ERROR_TYPE_BASE_URI + code));
        problemDetail.setTitle(title);
        problemDetail.setInstance(java.net.URI.create(request.getRequestURI()));
        return problemDetail;
    }
}