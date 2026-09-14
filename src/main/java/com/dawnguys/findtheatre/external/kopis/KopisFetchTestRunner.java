package com.dawnguys.findtheatre.external.kopis;

import com.dawnguys.findtheatre.external.kopis.dto.KopisPerformanceItem;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;

/**
 * KOPIS 조회 동작 확인용 임시 러너. 확인이 끝나면 지우거나 다음 단계(스케줄러)로 대체한다.
 */
@Component
@Profile("local")
@RequiredArgsConstructor
public class KopisFetchTestRunner implements CommandLineRunner {

    private final KopisClient kopisClient;

    @Override
    public void run(String... args) {
        List<KopisPerformanceItem> items = kopisClient.fetchPerformances(
                LocalDate.of(2026, 6, 1),
                LocalDate.of(2026, 6, 30),
                1,
                10
        );

        System.out.println("조회된 공연 수: " + items.size());
        items.forEach(item -> System.out.printf(
                "%s | %s | %s~%s | %s%n",
                item.getMt20id(), item.getTitle(),
                item.getStartDate(), item.getEndDate(),
                item.getFacilityName()
        ));
    }
}
