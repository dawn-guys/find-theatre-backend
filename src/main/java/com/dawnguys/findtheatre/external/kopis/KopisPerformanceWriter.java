package com.dawnguys.findtheatre.external.kopis;

import com.dawnguys.findtheatre.external.kopis.dto.KopisPerformanceDetailItem;
import com.dawnguys.findtheatre.performance.Performance;
import com.dawnguys.findtheatre.performance.PerformanceRepository;
import com.dawnguys.findtheatre.theatre.Theatre;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * KOPIS 상세 응답을 공연 한 건으로 저장한다(없으면 insert, 있으면 update).
 *
 * <p>동기화 서비스와 별도 빈인 이유: 기존 공연의 지연 로딩 컬렉션을 교체하려면 트랜잭션 안이어야 하는데
 * (open-in-view: false), 같은 클래스 안에서 부른 @Transactional 메서드는 프록시를 거치지 않아 적용되지 않는다.
 *
 * <p>KOPIS 호출은 여기서 하지 않는다. 호출·백오프 대기 동안 DB 커넥션을 잡고 있지 않도록
 * 호출부가 트랜잭션 밖에서 상세 응답과 극장을 먼저 준비해 넘긴다.
 */
@Component
@RequiredArgsConstructor
public class KopisPerformanceWriter {

    public enum Result { INSERTED, UPDATED }

    private final PerformanceRepository performanceRepository;

    @Transactional
    public Result upsert(KopisPerformanceDetailItem detail, Theatre theatre) {
        Performance source = KopisPerformanceMapper.toEntity(detail, theatre);
        Optional<Performance> existing = performanceRepository.findByKopisId(detail.getMt20id());
        if (existing.isPresent()) {
            existing.get().updateFrom(source);
            return Result.UPDATED;
        }
        performanceRepository.save(source);
        return Result.INSERTED;
    }
}
