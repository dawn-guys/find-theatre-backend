package com.dawnguys.findtheatre.common.exception;

import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.resource.NoResourceFoundException;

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

        // Spring이 자동으로 처리하는 예외들. 안전망보다 먼저 잡아 정확한 상태코드를 유지한다.
        @ExceptionHandler(NoResourceFoundException.class)
        public ResponseEntity<String> handleNoResourceFoundException(NoResourceFoundException e) {
                log.warn("존재하지 않는 요청 경로: {}", e.getResourcePath());
                return ResponseEntity.status(HttpStatus.NOT_FOUND).body("존재하지 않는 요청입니다.");
        }

        @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
        public ResponseEntity<String> handleMethodNotSupportedException(HttpRequestMethodNotSupportedException e) {
                log.warn("지원하지 않는 요청 방식: {}", e.getMessage());
                return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED).body("지원하지 않는 요청 방식입니다.");
        }

        @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
        public ResponseEntity<String> handleMediaTypeNotSupportedException(HttpMediaTypeNotSupportedException e) {
                log.warn("지원하지 않는 데이터 형식: {}", e.getMessage());
                return ResponseEntity.status(HttpStatus.UNSUPPORTED_MEDIA_TYPE).body("지원하지 않는 데이터 형식입니다.");
        }

        @ExceptionHandler(HttpMediaTypeNotAcceptableException.class)
        public ResponseEntity<String> handleMediaTypeNotAcceptableException(HttpMediaTypeNotAcceptableException e) {
                log.warn("요청한 응답 형식을 제공할 수 없음: {}", e.getMessage());
                return ResponseEntity.status(HttpStatus.NOT_ACCEPTABLE).body("요청한 응답 형식을 제공할 수 없습니다.");
        }

        // 완전히 예상치 못한 예외에 대한 최후 안전망. 반드시 마지막에 둔다.
        @ExceptionHandler(Exception.class)
        public ResponseEntity<String> handleUnexpectedException(Exception e) {
                log.error("예상치 못한 예외 발생", e);
                return ResponseEntity
                                .status(HttpStatus.INTERNAL_SERVER_ERROR)
                                .body("서버 오류가 발생했습니다. 잠시 후 다시 시도해주세요.");
        }
}