package com.dawnguys.findtheatre.common.exception;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.ConversionNotSupportedException;
import org.springframework.beans.TypeMismatchException;
import org.springframework.dao.DataIntegrityViolationException;
<<<<<<< HEAD
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
=======
import org.springframework.data.core.PropertyReferenceException;
import org.springframework.http.HttpStatus;
>>>>>>> f56bea438b0985038d6982c31a7008704692c606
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

<<<<<<< HEAD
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
=======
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
>>>>>>> f56bea438b0985038d6982c31a7008704692c606
}