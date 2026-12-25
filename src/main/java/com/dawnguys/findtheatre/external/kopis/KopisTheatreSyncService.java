package com.dawnguys.findtheatre.external.kopis;

import com.dawnguys.findtheatre.external.kopis.dto.KopisFacilityDetailItem;
import com.dawnguys.findtheatre.external.kopis.dto.KopisFacilityItem;
import com.dawnguys.findtheatre.theatre.RegionKeywordNormalizer;
import com.dawnguys.findtheatre.theatre.Theatre;
import com.dawnguys.findtheatre.theatre.TheatreRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class KopisTheatreSyncService {

    private final KopisClient kopisClient;
    private final KopisApiThrottle kopisApiThrottle;
    private final TheatreRepository theatreRepository;

    /**
     * 공연상세에서 얻은 mt10id/시설명만으로 새 극장을 만들되, 공연시설 API로 상세 정보까지 채워서 저장한다.
     * KOPIS 호출은 동기화의 실행 시간 한도(deadline)를 따른다.
     */
    public Theatre createTheatre(String mt10id, String fallbackName, KopisSyncDeadline deadline) {
        KopisFacilityDetailItem detail = kopisApiThrottle.call(() -> kopisClient.fetchFacilityDetail(mt10id), deadline);
        if (detail == null) {
            log.warn("경고: {} 공연시설상세 조회 결과가 없어 이름만 저장합니다.", mt10id);
            return theatreRepository.save(Theatre.builder().kopisId(mt10id).name(fallbackName).build());
        }

        String[] sidoGugun = searchSidoGugun(detail.getFacilityName(), detail.getAddress(), mt10id, deadline);
        return theatreRepository.save(KopisTheatreMapper.toNewEntity(detail, sidoGugun[0], sidoGugun[1]));
    }

    /**
     * sido/gugun은 공연시설상세 응답에 없어, 시설명으로 공연시설목록을 검색해 얻는다.
     * 검색 결과가 정확히 1건이 아니면(동명 시설 등) 목록의 값은 신뢰할 수 없다고 보고,
     * 상세 응답의 주소 앞 두 단어로 채운다. 주소로도 알 수 없으면 비워두고 경고를 남긴다.
     */
    private String[] searchSidoGugun(String facilityName, String address, String mt10id, KopisSyncDeadline deadline) {
        List<KopisFacilityItem> matches = kopisApiThrottle.call(() -> kopisClient.searchFacilitiesByName(facilityName), deadline);
        if (matches.size() == 1) {
            return new String[] { matches.get(0).getSido(), matches.get(0).getGugun() };
        }
        String[] fromAddress = RegionKeywordNormalizer.sidoGugunFromAddress(address);
        if (fromAddress[0] == null) {
            log.warn("경고: {}({}) 시도/구군 검색 결과가 {}건이고 주소로도 알 수 없어 비워 둡니다. 주소: {}",
                    facilityName, mt10id, matches.size(), address);
        }
        return fromAddress;
    }
}
