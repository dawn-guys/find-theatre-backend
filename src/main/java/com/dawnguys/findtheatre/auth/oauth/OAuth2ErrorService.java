package com.dawnguys.findtheatre.auth.oauth;

import java.time.Duration;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * OAuth2 로그인 실패 상세정보(예: 어느 provider로 가입된 이메일인지)를 Redis에 임시 저장하고,
 * 리다이렉트 URL에는 조회용 opaque 코드만 노출한다.
 *
 * provider 같은 세부정보를 URL 쿼리 파라미터에 직접 넣으면 브라우저 히스토리, 프록시/CDN 로그,
 * 프론트엔드 분석 도구 등에 "이 이메일이 이미 가입돼 있다"는 정보가 그대로 남는다.
 * 짧은 TTL의 1회용 코드로만 조회 가능하게 하면 이 노출을 막을 수 있다.
 */
@Service
@RequiredArgsConstructor
public class OAuth2ErrorService {

    private static final String KEY_PREFIX = "oauth-error:";
    private static final Duration TTL = Duration.ofMinutes(5);

    private final StringRedisTemplate redisTemplate;

    public String issue(String errorType, String detail) {
        String code = UUID.randomUUID().toString();
        String value = errorType + "|" + (detail == null ? "" : detail);
        redisTemplate.opsForValue().set(KEY_PREFIX + code, value, TTL);
        return code;
    }

    /**
     * 코드로 오류 상세정보를 1회 조회하고 즉시 삭제한다(재사용 및 추측 공격 방지).
     * 코드가 없거나 이미 소비됐거나 만료됐으면 null을 반환한다.
     *
     * 보안: 조회와 삭제를 원자적으로 처리하는 getAndDelete()를 사용해, 동시에 들어온
     * 두 요청이 같은 코드를 둘 다 읽어가는 레이스 컨디션을 막는다.
     */
    public OAuth2ErrorDetail consume(String code) {
        String key = KEY_PREFIX + code;
        String value = redisTemplate.opsForValue().getAndDelete(key);
        if (value == null) {
            return null;
        }

        String[] parts = value.split("\\|", 2);
        String errorType = parts[0];
        String detail = (parts.length > 1 && !parts[1].isBlank()) ? parts[1] : null;
        return new OAuth2ErrorDetail(errorType, detail);
    }

    public record OAuth2ErrorDetail(String errorType, String detail) {
    }
}