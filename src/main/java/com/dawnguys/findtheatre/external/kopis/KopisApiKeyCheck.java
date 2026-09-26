package com.dawnguys.findtheatre.external.kopis;

import com.dawnguys.findtheatre.performance.PerformanceStatus;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;

/**
 * 개발·운영 서버가 시작할 때 KOPIS 키를 확인한다.
 *
 * <p>서버에서 KOPIS 키는 공연 데이터를 채우는 유일한 통로인데, 키 문제는 다음 새벽 동기화가 멈춘 뒤에야 드러난다.
 * 그래서 키가 없거나 KOPIS가 오류 결과 코드(예: 02 키 오류)를 돌려주면 시작을 실패시켜 배포 시점에 드러나게 한다.
 * 네트워크 오류·시간 초과·차단은 키 문제가 아니므로 경고만 남기고 계속 뜬다(KOPIS 장애로 배포를 막지 않는다).
 * 스로틀을 거치지 않고 한 번만 부른다. 스로틀의 재시도 대기(최대 약 31분)만큼 시작이 멈추지 않게 하기 위해서다.
 * 스케줄러와 같은 dev·prod 프로필에서만 동작한다.
 */
@Slf4j
@Component
@Profile({"dev", "prod"})
@RequiredArgsConstructor
public class KopisApiKeyCheck implements ApplicationRunner {

    private final KopisClient kopisClient;
    private final KopisProperties kopisProperties;

    @Override
    public void run(ApplicationArguments args) {
        check(PerformanceStatus.today());
    }

    void check(LocalDate today) {
        String apiKey = kopisProperties.apiKey();
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException(
                    "KOPIS 키가 없습니다. dev·prod 서버는 매일 동기화를 위해 KOPIS_API_KEY가 필요합니다.");
        }
        try {
            kopisClient.fetchPerformances(today, today, 1, 1, null);
            log.info("KOPIS 키 확인 완료");
        } catch (KopisApiErrorException e) {
            throw new IllegalStateException("KOPIS 키 확인 실패. KOPIS_API_KEY를 확인하세요: " + e.getMessage(), e);
        } catch (RestClientException e) {
            log.warn("경고: KOPIS 호출 실패로 키를 확인하지 못했습니다. 앱은 계속 시작하며, 첫 새벽 동기화 결과로 확인하세요: {}",
                    e.getMessage());
        }
    }
}
