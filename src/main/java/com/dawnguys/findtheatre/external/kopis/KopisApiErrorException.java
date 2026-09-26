package com.dawnguys.findtheatre.external.kopis;

import lombok.Getter;

/**
 * KOPIS가 오류 결과 코드를 돌려줬다(예: 02 SERVICE KEY IS NOT REGISTERED ERROR).
 * 재시도해도 같은 결과이므로 KopisApiThrottle의 재시도 대상이 아니고, 동기화는 공연 1건의 문제가 아니라
 * 실행 중단으로 처리한다(KopisSyncAbortedException).
 */
@Getter
public class KopisApiErrorException extends KopisSyncAbortedException {

    private final String returnCode;

    public KopisApiErrorException(String api, String returnCode, String errorMessage) {
        super(String.format("KOPIS 오류 응답(%s) - returncode=%s, errmsg=%s", api, returnCode, errorMessage), null);
        this.returnCode = returnCode;
    }
}
