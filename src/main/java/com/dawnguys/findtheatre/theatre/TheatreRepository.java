package com.dawnguys.findtheatre.theatre;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface TheatreRepository extends JpaRepository<Theatre, Long> {
    List<Theatre> findByName(String name);

    Optional<Theatre> findByKopisId(String kopisId);

    List<Theatre> findByTelno(String telNo); // 극장 전화번호 //

    List<Theatre> findByLatitudeBetweenAndLongitudeBetween(Double swLat, Double neLat, Double swLng, Double neLng); // 사각형  화면 좌표
                                                                                                                    
    List<Theatre> findByNameContainingIgnoreCase(String keyword);          
    
    List<Theatre> findBySidoContainingOrGugunContaining(String sidoKeyword, String gugunKeyword);
                                                                                                                    

    // 실제로 극장이 존재하는 시/도-구/군 조합만 중복 없이 가져온다.
    // 검색 필터에 쓸 목록으로, 데이터가 없는 지역은 애초에 노출되지 않는다.
    @Query("select distinct t.sido as sido, t.gugun as gugun from Theatre t where t.sido is not null order by t.sido, t.gugun")
    List<SidoGugun> findDistinctSidoGugun();

    interface SidoGugun {
        String getSido();

        String getGugun();
    }
}