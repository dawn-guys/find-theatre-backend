package com.dawnguys.findtheatre.external.kopis;

import com.dawnguys.findtheatre.external.kopis.dto.KopisPerformanceDetailItem;
import com.dawnguys.findtheatre.external.kopis.dto.KopisPerformanceItem;
import com.dawnguys.findtheatre.performance.Performance;
import com.dawnguys.findtheatre.performance.PerformanceRepository;
import com.dawnguys.findtheatre.theatre.Theatre;
import com.dawnguys.findtheatre.theatre.TheatreRepository;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;

@Service
@RequiredArgsConstructor
public class KopisPerformanceSyncService {

    private static final int MAX_DATE_RANGE_DAYS = 31;
    private static final int PAGE_SIZE = 100;
    // 한 구간에서 비정상적으로 페이지가 끝나지 않는 경우(예: KOPIS가 같은 페이지를 반복 응답)
    // API를 무한 호출하며 재차단당하지 않도록 구간당 페이지 수 상한을 둔다.
    private static final int MAX_PAGES_PER_CHUNK = 50;

    private final KopisClient kopisClient;
    private final KopisApiThrottle kopisApiThrottle;
    private final KopisTheatreSyncService kopisTheatreSyncService;
    private final PerformanceRepository performanceRepository;
    private final TheatreRepository theatreRepository;

    public void importPerformances(LocalDate startDate, LocalDate endDate) {
        int importedCount = 0;
        int skippedCount = 0;
        int failedCount = 0;

        try {
            for (LocalDate chunkStart = startDate; !chunkStart.isAfter(endDate); chunkStart = chunkStart.plusDays(MAX_DATE_RANGE_DAYS)) {
                LocalDate chunkEnd = minDate(chunkStart.plusDays(MAX_DATE_RANGE_DAYS - 1), endDate);

                for (int page = 1; page <= MAX_PAGES_PER_CHUNK; page++) {
                    List<KopisPerformanceItem> items = fetchPage(chunkStart, chunkEnd, page);
                    if (items.isEmpty()) {
                        break;
                    }

                    for (KopisPerformanceItem item : items) {
                        if (performanceRepository.existsByKopisId(item.getMt20id())) {
                            skippedCount++;
                            continue;
                        }
                        try {
                            if (importPerformance(item.getMt20id())) {
                                importedCount++;
                            } else {
                                failedCount++;
                            }
                        } catch (RestClientException | KopisSyncAbortedException e) {
                            // KOPIS 호출 자체가 실패했거나(차단/네트워크 오류 등) 실행을 멈추라는 신호(인터럽트)라서
                            // 공연 1건의 문제가 아니다. 다음 공연으로 넘어가지 않고 즉시 중단한다.
                            throw e;
                        } catch (Exception e) {
                            // 이 공연 한 건의 데이터 형식 문제(예: 예상 밖 날짜 포맷)일 뿐이므로
                            // 이 건만 건너뛰고 계속 진행한다.
                            System.out.printf("경고: %s 적재 중 오류로 건너뜁니다 - %s%n", item.getMt20id(), e);
                            failedCount++;
                        }
                    }

                    if (page == MAX_PAGES_PER_CHUNK) {
                        System.out.printf("경고: %s~%s 구간이 페이지 상한(%d)에 도달해 중단했습니다.%n",
                                chunkStart, chunkEnd, MAX_PAGES_PER_CHUNK);
                    }
                }
            }
        } catch (RestClientException e) {
            System.out.printf("KOPIS 호출 실패로 적재를 중단합니다 - %s%n", e.getMessage());
        } catch (KopisSyncAbortedException e) {
            System.out.printf("KOPIS 적재가 중단됐습니다 - %s%n", e.getMessage());
        }

        System.out.printf("KOPIS 공연 적재 종료 - 신규: %d건, 스킵(이미 존재): %d건, 실패: %d건%n",
                importedCount, skippedCount, failedCount);
    }

    /**
     * @return 실제로 Performance가 저장됐으면 true, 상세 조회 실패 등으로 건너뛰었으면 false
     */
    private boolean importPerformance(String mt20id) {
        KopisPerformanceDetailItem detail = kopisApiThrottle.call(() -> kopisClient.fetchPerformanceDetail(mt20id));
        if (detail == null) {
            System.out.printf("경고: %s 상세 조회 결과가 없어 건너뜁니다.%n", mt20id);
            return false;
        }

        Theatre theatre = theatreRepository.findByKopisId(detail.getMt10id())
                .orElseGet(() -> kopisTheatreSyncService.createTheatre(detail.getMt10id(), detail.getFacilityName()));

        Performance performance = KopisPerformanceMapper.toEntity(detail, theatre);
        performanceRepository.save(performance);
        return true;
    }

    private List<KopisPerformanceItem> fetchPage(LocalDate chunkStart, LocalDate chunkEnd, int page) {
        return kopisApiThrottle.call(() -> kopisClient.fetchPerformances(chunkStart, chunkEnd, page, PAGE_SIZE, null));
    }

    private static LocalDate minDate(LocalDate a, LocalDate b) {
        return a.isBefore(b) ? a : b;
    }
}
