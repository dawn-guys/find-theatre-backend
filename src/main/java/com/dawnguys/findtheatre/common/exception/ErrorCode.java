package com.dawnguys.findtheatre.common.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
public enum ErrorCode {

    // 요청 파라미터 (여러 도메인이 함께 쓴다)
    INVALID_PAGE(HttpStatus.BAD_REQUEST, "page는 0 이상이어야 합니다."),
    INVALID_PAGE_SIZE(HttpStatus.BAD_REQUEST, "size는 1 이상 50 이하여야 합니다."),
    INVALID_MONTH_FORMAT(HttpStatus.BAD_REQUEST, "month는 yyyy-MM 형식이어야 합니다. 예: 2026-09"),
    INVALID_YEAR(HttpStatus.BAD_REQUEST, "year는 2000 이상 2100 이하여야 합니다."),

    // User
    DUPLICATE_EMAIL(HttpStatus.CONFLICT, "이미 사용 중인 이메일입니다."),
    USER_NOT_FOUND(HttpStatus.NOT_FOUND, "존재하지 않는 사용자입니다."),
    INVALID_CURRENT_PASSWORD(HttpStatus.BAD_REQUEST, "현재 비밀번호가 올바르지 않습니다."),
    NO_PASSWORD_SET(HttpStatus.BAD_REQUEST, "소셜 로그인으로 가입한 계정이라 비밀번호가 없습니다."),

    // Performance
    PERFORMANCE_NOT_FOUND(HttpStatus.NOT_FOUND, "존재하지 않는 공연입니다."),
    DISTRICT_REQUIRES_AREA(HttpStatus.BAD_REQUEST, "구/군을 선택하려면 시/도를 먼저 선택해야 합니다."),
    INVALID_PERFORMANCE_STATE(HttpStatus.BAD_REQUEST, "유효하지 않은 공연 상태 값입니다."),

    // Wishlist
    WISHLIST_ALREADY_EXISTS(HttpStatus.CONFLICT, "이미 찜한 공연입니다."),
    WISHLIST_NOT_FOUND(HttpStatus.NOT_FOUND, "찜하지 않은 공연입니다."),

    NOTIFICATION_NOT_FOUND(HttpStatus.NOT_FOUND, "존재하지 않는 알림입니다."),

    // Theatre
    THEATRE_NOT_FOUND(HttpStatus.NOT_FOUND, "존재하지 않는 극장입니다."),
    INVALID_BOUNDS(HttpStatus.BAD_REQUEST, "잘못된 지도 범위입니다."),
    INVALID_COORDINATE(HttpStatus.BAD_REQUEST, "잘못된 좌표입니다."),
    EMPTY_KEYWORD(HttpStatus.BAD_REQUEST, "검색어를 입력해주세요."),
    GEOCODING_FAILED(HttpStatus.SERVICE_UNAVAILABLE, "위치 검색에 실패했습니다. 잠시 후 다시 시도해주세요."),

    // Holiday
    HOLIDAY_FETCH_FAILED(HttpStatus.SERVICE_UNAVAILABLE, "공휴일 정보를 불러오지 못했습니다. 잠시 후 다시 시도해주세요."),

    // Auth
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "이메일 또는 비밀번호가 올바르지 않습니다."),
    INVALID_REFRESH_TOKEN(HttpStatus.UNAUTHORIZED, "유효하지 않은 리프레시 토큰입니다."),
    INVALID_OAUTH_CODE(HttpStatus.UNAUTHORIZED, "유효하지 않거나 만료된 소셜 로그인 코드입니다."),
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "인증이 필요합니다. 로그인 후 다시 시도해주세요."),
    FORBIDDEN(HttpStatus.FORBIDDEN, "이 요청에 대한 권한이 없습니다."),
    EMAIL_SEND_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "이메일 발송에 실패했습니다."),
    INVALID_VERIFICATION_CODE(HttpStatus.BAD_REQUEST, "인증코드가 일치하지 않습니다."),
    VERIFICATION_CODE_EXPIRED(HttpStatus.BAD_REQUEST, "인증코드가 만료되었습니다."),
    EMAIL_NOT_VERIFIED(HttpStatus.BAD_REQUEST, "이메일 인증이 필요합니다."),
    SAME_AS_OLD_PASSWORD(HttpStatus.BAD_REQUEST, "새 비밀번호는 기존 비밀번호와 달라야 합니다."),
    EMAIL_SEND_COOLDOWN(HttpStatus.TOO_MANY_REQUESTS, "잠시 후 다시 시도해주세요."),
    TOO_MANY_VERIFICATION_ATTEMPTS(HttpStatus.TOO_MANY_REQUESTS, "인증 시도 횟수를 초과했습니다. 다시 발송해주세요."),
    LOGIN_LOCKED(HttpStatus.TOO_MANY_REQUESTS, "로그인 시도가 너무 많습니다. 잠시 후 다시 시도해주세요."),
    WITHDRAWAL_LOCKED(HttpStatus.TOO_MANY_REQUESTS, "탈퇴 시도가 너무 많습니다. 잠시 후 다시 시도해주세요."),
    DATA_CONFLICT(HttpStatus.CONFLICT, "요청을 처리할 수 없습니다. 입력값을 다시 확인해주세요.");

    private final HttpStatus status;
    private final String message;

    ErrorCode(HttpStatus status, String message) {
        this.status = status;
        this.message = message;
    }

    // RFC 9457 "type" 필드용 슬러그. PERFORMANCE_NOT_FOUND -> "performance-not-found"
    public String getCode() {
        return name().toLowerCase().replace("_", "-");
    }

    // RFC 9457 "title" 필드용. PERFORMANCE_NOT_FOUND -> "Performance Not Found"
    public String getTitle() {
        String[] words = name().toLowerCase().split("_");
        StringBuilder sb = new StringBuilder();
        for (String word : words) {
            sb.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1)).append(" ");
        }
        return sb.toString().trim();
    }
}