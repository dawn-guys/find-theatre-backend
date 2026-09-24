package com.dawnguys.findtheatre.common.exception;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.ConversionNotSupportedException;
import org.springframework.beans.TypeMismatchException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.core.PropertyReferenceException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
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

        // 정렬(sort) 파라미터에 존재하지 않는 필드명을 보내면 발생한다.
        // 서버 오류가 아니라 클라이언트가 잘못된 값을 보낸 것이므로 400으로 응답한다.
        @ExceptionHandler(PropertyReferenceException.class)
        public ResponseEntity<String> handlePropertyReferenceException(PropertyReferenceException e) {
                log.warn("잘못된 정렬(sort) 필드 요청: {}", e.getMessage());
                return ResponseEntity.badRequest().body("정렬 기준으로 사용할 수 없는 필드입니다.");
        }

        // TypeMismatchException의 하위 타입이지만, 이건 사용자가 잘못 보낸 게 아니라
        // 서버가 해당 타입으로 변환하는 방법 자체를 모르는 서버 설정/구현 문제라
        // 500으로 응답해야 한다. 더 구체적인 타입이라 아래 TypeMismatchException
        // 핸들러보다 먼저 처리된다.
        @ExceptionHandler(ConversionNotSupportedException.class)
        public ResponseEntity<String> handleConversionNotSupportedException(ConversionNotSupportedException e) {
                log.error("서버 타입 변환 설정 오류", e);
                return ResponseEntity
                                .status(HttpStatus.INTERNAL_SERVER_ERROR)
                                .body("서버 오류가 발생했습니다. 잠시 후 다시 시도해주세요.");
        }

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