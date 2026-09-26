package com.dawnguys.findtheatre.external.kopis;

import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * 2026-09-15 ~ 2026-10-15 공연을 KOPIS에서 조회해 DB에 적재하는 일회성 러너.
 * 팀원이 로컬 DB를 채울 때 쓰는 용도라, 전체 범위(원래 ~12-31)를 다 받으면 너무 오래 걸려서
 * 1개월로 줄여뒀다 — 로컬 개발/테스트에 필요한 표본 데이터로는 이 정도면 충분하다.
 * 극장은 공연이 실제로 참조하는 시설만 그때그때 만든다(KopisPerformanceSyncService 내부에서 처리) —
 * KOPIS에 등록된 공연시설 전체를 미리 크롤링하는 건 시간이 너무 오래 걸려 하지 않는다.
 * local 프로파일만으로는 실행되지 않도록 kopis-import 프로파일을 별도로 요구한다 —
 * 로컬에서 앱을 띄울 때마다 KOPIS를 호출해 차단당하는 일을 막기 위함이다.
 */
@Component
@Profile("kopis-import")
@RequiredArgsConstructor
public class KopisPerformanceImportRunner implements CommandLineRunner {

    private final KopisPerformanceSyncService kopisPerformanceSyncService;

    @Override
    public void run(String... args) {
        kopisPerformanceSyncService.sync(
                KopisSyncRequest.insertOnly(LocalDate.of(2026, 9, 15), LocalDate.of(2026, 10, 15)));
    }
}
