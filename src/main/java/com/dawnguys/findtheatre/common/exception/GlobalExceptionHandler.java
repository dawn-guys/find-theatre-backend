package com.dawnguys.findtheatre.common.exception;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.TypeMismatchException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.core.PropertyReferenceException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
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

    // 정렬(sort) 파라미터에 존재하지 않는 필드명을 보내면 발생한다.
    // 서버 오류가 아니라 클라이언트가 잘못된 값을 보낸 것이므로 400으로 응답한다.
    @ExceptionHandler(PropertyReferenceException.class)
    public ResponseEntity<String> handlePropertyReferenceException(PropertyReferenceException e) {
        log.warn("잘못된 정렬(sort) 필드 요청: {}", e.getMessage());
        return ResponseEntity.badRequest().body("정렬 기준으로 사용할 수 없는 필드입니다.");
    }

    // MethodArgumentTypeMismatchException(구체적인 하위 타입)의 부모 클래스로 잡는다.
    // 쿼리 파라미터/경로 변수에 기대한 타입과 다른 값이 오면 발생한다.
    // 예: 숫자 자리에 문자, 날짜 형식이 아닌 문자열(2026-13-45) 등.
    @ExceptionHandler(TypeMismatchException.class)
    public ResponseEntity<String> handleTypeMismatchException(TypeMismatchException e) {
        log.warn("잘못된 파라미터 타입: {}", e.getMessage());
        return ResponseEntity.badRequest().body("요청 파라미터 값이 올바르지 않습니다.");
    }

    // 요청 본문(JSON)이 문법적으로 깨져 있거나, 파싱할 수 없는 형식일 때 발생한다.
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<String> handleMessageNotReadableException(HttpMessageNotReadableException e) {
        log.warn("요청 본문 파싱 실패: {}", e.getMessage());
        return ResponseEntity.badRequest().body("요청 형식이 올바르지 않습니다.");
    }
}