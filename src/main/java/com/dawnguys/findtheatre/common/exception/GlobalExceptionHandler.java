package com.dawnguys.findtheatre.common.exception;

import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<String> handleBusinessException(BusinessException e) {
        log.warn("BusinessException 발생: {}", e.getErrorCode());
        return ResponseEntity
                .status(e.getErrorCode().getStatus())
                .body(e.getErrorCode().getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<String> handleValidationException(MethodArgumentNotValidException e) {
        String message = e.getBindingResult().getFieldErrors().stream()
                .map(FieldError::getDefaultMessage)
                .findFirst()
                .orElse("잘못된 요청입니다.");

        log.warn("Validation 실패: {}", message);
        return ResponseEntity.badRequest().body(message);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<String> handleDataIntegrityViolationException(DataIntegrityViolationException e) {
        log.warn("DB 제약조건 위반: {}", e.getMessage());
        return ResponseEntity
                .status(ErrorCode.DATA_CONFLICT.getStatus())
                .body(ErrorCode.DATA_CONFLICT.getMessage());
    }

    // 위 핸들러들이 예상하지 못한, 완전히 새로운 예외에 대한 최후의 안전망.
    // 클라이언트에게는 내부 구현(어떤 예외인지, 어디서 났는지)을 드러내지 않는
    // 일반 메시지만 응답하고, 실제 원인은 서버 로그에 남겨 추적할 수 있게 한다.
    // 반드시 이 클래스의 마지막 핸들러로 두어야 한다(더 구체적인 예외들이
    // 먼저 처리되고, 여기는 정말 아무것도 안 잡힌 경우에만 실행된다).
    @ExceptionHandler(Exception.class)
    public ResponseEntity<String> handleUnexpectedException(Exception e) {
        log.error("예상치 못한 예외 발생", e);
        return ResponseEntity
                .status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body("서버 오류가 발생했습니다. 잠시 후 다시 시도해주세요.");
    }
}